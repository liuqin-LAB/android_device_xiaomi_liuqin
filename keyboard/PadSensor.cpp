/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

#include "PadSensor.h"

#include <aidl/android/frameworks/sensorservice/BnEventQueueCallback.h>
#include <aidl/android/frameworks/sensorservice/ISensorManager.h>
#include <android/binder_manager.h>

#include <array>
#include <chrono>
#include <condition_variable>
#include <mutex>
#include <optional>
#include <utility>

namespace xiaomi::keyboard {

using aidl::android::frameworks::sensorservice::BnEventQueueCallback;
using aidl::android::frameworks::sensorservice::IEventQueue;
using aidl::android::frameworks::sensorservice::ISensorManager;
using aidl::android::hardware::sensors::Event;
using aidl::android::hardware::sensors::SensorInfo;
using aidl::android::hardware::sensors::SensorType;
using namespace std::chrono_literals;

struct PadSensor::State : std::enable_shared_from_this<State> {
    std::mutex lock;
    std::condition_variable changed;
    bool enabled = false;
    bool stopping = false;
    uint64_t generation = 0;
    std::optional<std::array<float, 3>> sample;

    void run(const Callback& callback);
};

class PadSensor::Listener final : public BnEventQueueCallback {
  public:
    Listener(const std::shared_ptr<State>& state, uint64_t generation, int32_t handle)
        : mState(state), mGeneration(generation), mHandle(handle) {}

    ndk::ScopedAStatus onEvent(const Event& event) override {
        if (event.sensorHandle != mHandle || event.sensorType != SensorType::ACCELEROMETER ||
            event.payload.getTag() != Event::EventPayload::vec3) {
            return ndk::ScopedAStatus::ok();
        }
        if (auto state = mState.lock()) {
            const auto& v = event.payload.get<Event::EventPayload::vec3>();
            std::lock_guard guard(state->lock);
            if (state->generation == mGeneration) {
                state->sample = {v.x, v.y, v.z};
                state->changed.notify_one();
            }
        }
        return ndk::ScopedAStatus::ok();
    }

  private:
    const std::weak_ptr<State> mState;
    const uint64_t mGeneration;
    const int32_t mHandle;
};

PadSensor::PadSensor(Callback callback)
    : mState(std::make_shared<State>()),
      mThread([state = mState, callback = std::move(callback)] { state->run(callback); }) {}

PadSensor::~PadSensor() {
    {
        std::lock_guard guard(mState->lock);
        mState->stopping = true;
        ++mState->generation;
    }
    mState->changed.notify_one();
    if (mThread.get_id() == std::this_thread::get_id()) {
        // The callback may have released the last reference to its owner.
        mThread.detach();
    } else {
        mThread.join();
    }
}

void PadSensor::setEnabled(bool enabled) {
    std::lock_guard guard(mState->lock);
    if (mState->enabled == enabled) return;
    mState->enabled = enabled;
    ++mState->generation;
    mState->changed.notify_one();
}

void PadSensor::State::run(const Callback& callback) {
    constexpr int32_t kSamplingPeriodUs = 200'000;  // SensorManager.SENSOR_DELAY_NORMAL
    const std::string service = std::string(ISensorManager::descriptor) + "/default";
    std::unique_lock guard(lock);
    while (true) {
        changed.wait(guard, [&] { return stopping || enabled; });
        if (stopping) return;

        // Ignore in-flight events from the previous queue, including across a fast off/on.
        const uint64_t session = ++generation;
        sample.reset();
        guard.unlock();

        auto manager = ISensorManager::fromBinder(
                ndk::SpAIBinder(AServiceManager_checkService(service.c_str())));
        SensorInfo sensor;
        std::shared_ptr<IEventQueue> queue;
        bool active = false;
        if (manager && manager->getDefaultSensor(SensorType::ACCELEROMETER, &sensor).isOk()) {
            auto listener = ndk::SharedRefBase::make<Listener>(shared_from_this(), session,
                                                              sensor.sensorHandle);
            active = manager->createEventQueue(listener, &queue).isOk() && queue &&
                     queue->enableSensor(sensor.sensorHandle, kSamplingPeriodUs, 0).isOk();
        }

        guard.lock();
        if (active) {
            // A continuous sensor going silent can indicate a restarted sensor service.
            while (changed.wait_for(guard, 5s, [&] { return session != generation || sample; })) {
                if (session != generation) break;
                const auto [x, y, z] = *sample;
                sample.reset();
                guard.unlock();
                callback(x, y, z);
                guard.lock();
            }
        } else {
            // The vendor service can start before system_server publishes ISensorManager.
            changed.wait_for(guard, 2s, [&] { return session != generation; });
        }

        guard.unlock();
        if (active) queue->disableSensor(sensor.sensorHandle);
        queue.reset();
        manager.reset();
        guard.lock();
    }
}

}  // namespace xiaomi::keyboard
