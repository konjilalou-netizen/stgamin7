#include <jni.h>
#include <android/log.h>
#include <android/native_window_jni.h>
#include <media/NdkMediaCodec.h>
#include <media/NdkMediaFormat.h>

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <iomanip>
#include <mutex>
#include <sstream>
#include <string>
#include <type_traits>
#include <vector>

#ifndef CROWN_HAS_LIBCHIAKI
#error "libchiaki (streetpea/chiaki-ng) is required to build libchiaki_jni.so. Dummy/stub builds are prohibited."
#endif

#include <chiaki/audio.h>
#include <chiaki/controller.h>
#include <chiaki/log.h>
#include <chiaki/opusdecoder.h>
#include <chiaki/regist.h>
#include <chiaki/session.h>

#define LOG_TAG "CrownChiakiJNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

JavaVM* gJvm = nullptr;

class ScopedJniEnv {
public:
    ScopedJniEnv() {
        if (!gJvm) return;
        jint res = gJvm->GetEnv(reinterpret_cast<void**>(&env_), JNI_VERSION_1_6);
        if (res == JNI_EDETACHED) {
            if (gJvm->AttachCurrentThread(&env_, nullptr) == JNI_OK) {
                attached_ = true;
            }
        }
    }

    ~ScopedJniEnv() {
        if (attached_ && gJvm) {
            gJvm->DetachCurrentThread();
        }
    }

    JNIEnv* get() const { return env_; }

private:
    JNIEnv* env_ = nullptr;
    bool attached_ = false;
};

void onChiakiAndroidLog(ChiakiLogLevel level, const char* msg, void* /*user*/) {
    if (!msg) return;
    int prio = ANDROID_LOG_INFO;
    switch (level) {
        case CHIAKI_LOG_DEBUG: prio = ANDROID_LOG_DEBUG; break;
        case CHIAKI_LOG_VERBOSE: prio = ANDROID_LOG_VERBOSE; break;
        case CHIAKI_LOG_INFO: prio = ANDROID_LOG_INFO; break;
        case CHIAKI_LOG_WARNING: prio = ANDROID_LOG_WARN; break;
        case CHIAKI_LOG_ERROR: prio = ANDROID_LOG_ERROR; break;
        default: prio = ANDROID_LOG_INFO; break;
    }
    __android_log_print(prio, "CrownChiakiCore", "%s", msg);
}

std::string toHex(const uint8_t* data, size_t len) {
    std::ostringstream oss;
    oss << std::hex << std::setfill('0');
    for (size_t i = 0; i < len; ++i) {
        oss << std::setw(2) << static_cast<int>(data[i]);
    }
    return oss.str();
}

std::string formatMacBytes(const uint8_t* mac, size_t len) {
    if (!mac || len == 0) return "";
    std::ostringstream oss;
    oss << std::hex << std::uppercase << std::setfill('0');
    for (size_t i = 0; i < len; ++i) {
        if (i > 0) oss << ':';
        oss << std::setw(2) << static_cast<int>(mac[i]);
    }
    return oss.str();
}

template <size_t N>
std::string boundedString(const char (&buf)[N]) {
    size_t len = 0;
    while (len < N && buf[len] != '\0') {
        ++len;
    }
    return std::string(buf, len);
}

// SFINAE helpers to remain compatible across chiaki-ng field naming variations (server_mac vs ps4_mac)
template <typename T, typename = void>
struct HasServerMac : std::false_type {};
template <typename T>
struct HasServerMac<T, std::void_t<decltype(std::declval<T>().server_mac)>> : std::true_type {};

template <typename T, typename = void>
struct HasServerNickname : std::false_type {};
template <typename T>
struct HasServerNickname<T, std::void_t<decltype(std::declval<T>().server_nickname)>> : std::true_type {};

template <typename T, typename = void>
struct HasAutoDowngrade : std::false_type {};
template <typename T>
struct HasAutoDowngrade<T, std::void_t<decltype(std::declval<T>().video_profile_auto_downgrade)>> : std::true_type {};

template <typename T, typename = void>
struct HasPsnAccountId : std::false_type {};
template <typename T>
struct HasPsnAccountId<T, std::void_t<decltype(std::declval<T>().psn_account_id)>> : std::true_type {};

template <typename HostT>
std::string extractHostMac(const HostT& host) {
    if constexpr (HasServerMac<HostT>::value) {
        using FieldT = std::remove_cv_t<std::remove_reference_t<decltype(host.server_mac)>>;
        if constexpr (std::is_array_v<FieldT> && std::is_same_v<std::remove_extent_t<FieldT>, uint8_t>) {
            return formatMacBytes(host.server_mac, sizeof(host.server_mac));
        } else if constexpr (std::is_array_v<FieldT> && std::is_same_v<std::remove_extent_t<FieldT>, char>) {
            return boundedString(host.server_mac);
        } else {
            return formatMacBytes(reinterpret_cast<const uint8_t*>(&host.server_mac), sizeof(host.server_mac));
        }
    } else {
        return formatMacBytes(host.ps4_mac, sizeof(host.ps4_mac));
    }
}

template <typename HostT>
std::string extractHostNickname(const HostT& host) {
    if constexpr (HasServerNickname<HostT>::value) {
        return boundedString(host.server_nickname);
    } else {
        return boundedString(host.ps4_nickname);
    }
}

std::vector<uint8_t> fromHex(const std::string& hex) {
    std::vector<uint8_t> out;
    out.reserve(hex.size() / 2);
    for (size_t i = 0; i + 1 < hex.size(); i += 2) {
        uint8_t b = static_cast<uint8_t>(std::strtol(hex.substr(i, 2).c_str(), nullptr, 16));
        out.push_back(b);
    }
    return out;
}

struct CrownChiakiSessionContext {
    std::string stationId;
    std::string videoMime = "video/avc";
    int videoWidth = 1280;
    int videoHeight = 720;
    std::atomic<uint32_t> audioChannels{2};

    std::mutex mutex;
    ANativeWindow* window = nullptr;
    AMediaCodec* videoCodec = nullptr;
    std::atomic<bool> running{false};

    // Global JNI references for AudioTrack sink & Kotlin event callbacks
    jobject audioOutputRef = nullptr;
    jmethodID audioConfigureMethod = nullptr;
    jmethodID audioWritePcmMethod = nullptr;

    jobject eventListenerRef = nullptr;
    jmethodID onConnectedMethod = nullptr;
    jmethodID onQuitMethod = nullptr;
    jmethodID onVideoStatsMethod = nullptr;

    ChiakiLog log{};
    ChiakiOpusDecoder opusDecoder{};
    bool opusInitialized = false;
    ChiakiSession session{};

    void releaseCodecLocked() {
        if (videoCodec) {
            AMediaCodec_stop(videoCodec);
            AMediaCodec_delete(videoCodec);
            videoCodec = nullptr;
        }
    }

    void configureCodecLocked() {
        releaseCodecLocked();
        if (!window) return;

        videoCodec = AMediaCodec_createDecoderByType(videoMime.c_str());
        if (!videoCodec) {
            LOGE("Failed to create AMediaCodec for %s", videoMime.c_str());
            return;
        }
        AMediaFormat* fmt = AMediaFormat_new();
        AMediaFormat_setString(fmt, AMEDIAFORMAT_KEY_MIME, videoMime.c_str());
        AMediaFormat_setInt32(fmt, AMEDIAFORMAT_KEY_WIDTH, videoWidth);
        AMediaFormat_setInt32(fmt, AMEDIAFORMAT_KEY_HEIGHT, videoHeight);
        // Request low-latency decode where supported by the SoC decoder
        AMediaFormat_setInt32(fmt, "low-latency", 1);

        media_status_t st = AMediaCodec_configure(videoCodec, fmt, window, nullptr, 0);
        AMediaFormat_delete(fmt);

        if (st == AMEDIA_OK) {
            media_status_t startSt = AMediaCodec_start(videoCodec);
            if (startSt == AMEDIA_OK) {
                LOGI("AMediaCodec started (%s %dx%d) for station=%s",
                     videoMime.c_str(), videoWidth, videoHeight, stationId.c_str());
            } else {
                LOGE("AMediaCodec_start failed: %d", startSt);
                AMediaCodec_delete(videoCodec);
                videoCodec = nullptr;
            }
        } else {
            LOGE("AMediaCodec_configure failed (%s %dx%d): %d",
                 videoMime.c_str(), videoWidth, videoHeight, st);
            AMediaCodec_delete(videoCodec);
            videoCodec = nullptr;
        }
    }

    void pushVideoFrame(const uint8_t* buf, size_t bufSize) {
        std::lock_guard<std::mutex> lock(mutex);
        if (!videoCodec || !buf || bufSize == 0) return;

        ssize_t inIdx = AMediaCodec_dequeueInputBuffer(videoCodec, 8000);
        if (inIdx >= 0) {
            size_t cap = 0;
            uint8_t* inBuf = AMediaCodec_getInputBuffer(videoCodec, static_cast<size_t>(inIdx), &cap);
            if (inBuf && cap >= bufSize) {
                std::memcpy(inBuf, buf, bufSize);
                const auto ptsUs = std::chrono::duration_cast<std::chrono::microseconds>(
                    std::chrono::steady_clock::now().time_since_epoch()
                ).count();
                AMediaCodec_queueInputBuffer(
                    videoCodec,
                    static_cast<size_t>(inIdx),
                    0,
                    bufSize,
                    static_cast<uint64_t>(ptsUs),
                    0
                );
            } else {
                LOGW("Input buffer too small (cap=%zu, frame=%zu)", cap, bufSize);
                AMediaCodec_queueInputBuffer(videoCodec, static_cast<size_t>(inIdx), 0, 0, 0, 0);
            }
        }

        AMediaCodecBufferInfo info{};
        while (true) {
            ssize_t outIdx = AMediaCodec_dequeueOutputBuffer(videoCodec, &info, 0);
            if (outIdx >= 0) {
                AMediaCodec_releaseOutputBuffer(videoCodec, static_cast<size_t>(outIdx), true);
            } else if (outIdx == AMEDIACODEC_INFO_OUTPUT_FORMAT_CHANGED) {
                AMediaFormat* newFmt = AMediaCodec_getOutputFormat(videoCodec);
                if (newFmt) {
                    int32_t w = videoWidth;
                    int32_t h = videoHeight;
                    AMediaFormat_getInt32(newFmt, AMEDIAFORMAT_KEY_WIDTH, &w);
                    AMediaFormat_getInt32(newFmt, AMEDIAFORMAT_KEY_HEIGHT, &h);
                    LOGI("Decoder output format changed: %dx%d", w, h);
                    AMediaFormat_delete(newFmt);
                }
            } else {
                break;
            }
        }
    }

    void notifyAudioSettings(uint32_t channels, uint32_t rate) {
        audioChannels.store(channels > 0 ? channels : 2);
        if (!audioOutputRef || !audioConfigureMethod) return;
        ScopedJniEnv scoped;
        JNIEnv* env = scoped.get();
        if (!env) return;
        env->CallVoidMethod(
            audioOutputRef,
            audioConfigureMethod,
            static_cast<jint>(channels),
            static_cast<jint>(rate)
        );
        if (env->ExceptionCheck()) env->ExceptionClear();
    }

    void pushAudioPcm(const int16_t* samples, size_t totalShortCount) {
        if (!audioOutputRef || !audioWritePcmMethod || !samples || totalShortCount == 0) return;
        ScopedJniEnv scoped;
        JNIEnv* env = scoped.get();
        if (!env) return;

        jshortArray arr = env->NewShortArray(static_cast<jsize>(totalShortCount));
        if (!arr) return;
        env->SetShortArrayRegion(arr, 0, static_cast<jsize>(totalShortCount), reinterpret_cast<const jshort*>(samples));
        env->CallVoidMethod(audioOutputRef, audioWritePcmMethod, arr, static_cast<jint>(totalShortCount));
        env->DeleteLocalRef(arr);
        if (env->ExceptionCheck()) env->ExceptionClear();
    }

    void notifyConnected() {
        if (!eventListenerRef || !onConnectedMethod) return;
        ScopedJniEnv scoped;
        JNIEnv* env = scoped.get();
        if (!env) return;
        jstring jId = env->NewStringUTF(stationId.c_str());
        env->CallVoidMethod(eventListenerRef, onConnectedMethod, jId);
        env->DeleteLocalRef(jId);
        if (env->ExceptionCheck()) env->ExceptionClear();
    }

    void notifyQuit(const std::string& reason) {
        if (!eventListenerRef || !onQuitMethod) return;
        ScopedJniEnv scoped;
        JNIEnv* env = scoped.get();
        if (!env) return;
        jstring jId = env->NewStringUTF(stationId.c_str());
        jstring jReason = env->NewStringUTF(reason.c_str());
        env->CallVoidMethod(eventListenerRef, onQuitMethod, jId, jReason);
        env->DeleteLocalRef(jId);
        env->DeleteLocalRef(jReason);
        if (env->ExceptionCheck()) env->ExceptionClear();
    }

    void notifyVideoStats(int32_t framesLost, bool frameRecovered) {
        if (!eventListenerRef || !onVideoStatsMethod) return;
        if (framesLost <= 0 && !frameRecovered) return;
        ScopedJniEnv scoped;
        JNIEnv* env = scoped.get();
        if (!env) return;
        jstring jId = env->NewStringUTF(stationId.c_str());
        env->CallVoidMethod(
            eventListenerRef,
            onVideoStatsMethod,
            jId,
            static_cast<jint>(framesLost),
            frameRecovered ? JNI_TRUE : JNI_FALSE
        );
        env->DeleteLocalRef(jId);
        if (env->ExceptionCheck()) env->ExceptionClear();
    }

    void releaseJniRefs(JNIEnv* env) {
        if (!env) return;
        if (audioOutputRef) {
            env->DeleteGlobalRef(audioOutputRef);
            audioOutputRef = nullptr;
        }
        if (eventListenerRef) {
            env->DeleteGlobalRef(eventListenerRef);
            eventListenerRef = nullptr;
        }
    }

    ~CrownChiakiSessionContext() {
        std::lock_guard<std::mutex> lock(mutex);
        releaseCodecLocked();
        if (window) {
            ANativeWindow_release(window);
            window = nullptr;
        }
    }
};

// chiaki-ng 5-arg video callback
bool onVideoSampleNg(uint8_t* buf, size_t buf_size, int32_t frames_lost, bool frame_recovered, void* user) {
    auto* ctx = static_cast<CrownChiakiSessionContext*>(user);
    if (!ctx || !ctx->running.load()) return true;
    ctx->pushVideoFrame(buf, buf_size);
    if (frames_lost > 0 || frame_recovered) {
        ctx->notifyVideoStats(frames_lost, frame_recovered);
    }
    return true;
}

// Legacy 3-arg video callback fallback
bool onVideoSampleLegacy(uint8_t* buf, size_t buf_size, void* user) {
    auto* ctx = static_cast<CrownChiakiSessionContext*>(user);
    if (!ctx || !ctx->running.load()) return true;
    ctx->pushVideoFrame(buf, buf_size);
    return true;
}

void bindVideoSampleCallback(ChiakiSession* session, CrownChiakiSessionContext* ctx) {
    if constexpr (std::is_same_v<ChiakiVideoSampleCallback, bool (*)(uint8_t*, size_t, int32_t, bool, void*)>) {
        chiaki_session_set_video_sample_cb(session, onVideoSampleNg, ctx);
    } else {
        chiaki_session_set_video_sample_cb(session, onVideoSampleLegacy, ctx);
    }
}

void onAudioSettings(uint32_t channels, uint32_t rate, void* user) {
    auto* ctx = static_cast<CrownChiakiSessionContext*>(user);
    if (!ctx || !ctx->running.load()) return;
    ctx->notifyAudioSettings(channels, rate);
}

void onAudioFrame(int16_t* buf, size_t samples_per_channel, void* user) {
    auto* ctx = static_cast<CrownChiakiSessionContext*>(user);
    if (!ctx || !ctx->running.load()) return;
    // ChiakiOpusDecoder delivers samples_count per channel (interleaved PCM16)
    const size_t totalShorts = samples_per_channel * static_cast<size_t>(ctx->audioChannels.load());
    ctx->pushAudioPcm(buf, totalShorts);
}

void onSessionEvent(ChiakiEvent* event, void* user) {
    auto* ctx = static_cast<CrownChiakiSessionContext*>(user);
    if (!ctx || !event) return;
    switch (event->type) {
        case CHIAKI_EVENT_CONNECTED:
            ctx->notifyConnected();
            break;
        case CHIAKI_EVENT_QUIT: {
            std::string reason = chiaki_quit_reason_string(event->quit.reason);
            if (event->quit.reason_str && std::strlen(event->quit.reason_str) > 0) {
                reason += ": ";
                reason += event->quit.reason_str;
            }
            ctx->running.store(false);
            ctx->notifyQuit(reason);
            break;
        }
        default:
            break;
    }
}

} // namespace

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* /*reserved*/) {
    gJvm = vm;
    LOGI("libchiaki_jni loaded (real libchiaki linked)");
    return JNI_VERSION_1_6;
}

JNIEXPORT jstring JNICALL
Java_com_example_hardware_ChiakiNativeBridge_nativeRegisterConsole(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring jHostIp,
    jboolean jIsPs5,
    jbyteArray jPsnAccountIdBytes,
    jint jPin
) {
    const char* hostIp = env->GetStringUTFChars(jHostIp, nullptr);
    jsize accountLen = jPsnAccountIdBytes ? env->GetArrayLength(jPsnAccountIdBytes) : 0;

    if (accountLen != 8) {
        env->ReleaseStringUTFChars(jHostIp, hostIp);
        return env->NewStringUTF("ERR|PSN Account ID must decode to exactly 8 binary bytes");
    }

    uint8_t accountBytes[8] = {0};
    env->GetByteArrayRegion(jPsnAccountIdBytes, 0, 8, reinterpret_cast<jbyte*>(accountBytes));

    ChiakiLog log{};
    chiaki_log_init(&log, CHIAKI_LOG_ALL & ~CHIAKI_LOG_VERBOSE, onChiakiAndroidLog, nullptr);

    ChiakiRegistInfo info{};
    info.target = (jIsPs5 == JNI_TRUE) ? CHIAKI_TARGET_PS5_1 : CHIAKI_TARGET_PS4_10;
    info.host = hostIp;
    info.broadcast = false;
    info.pin = static_cast<uint32_t>(jPin);
    if constexpr (HasPsnAccountId<ChiakiRegistInfo>::value) {
        info.psn_online_id = nullptr;
        std::memcpy(info.psn_account_id, accountBytes, sizeof(accountBytes));
    }

    struct RegistResultHolder {
        std::mutex mtx;
        std::condition_variable cv;
        bool finished = false;
        std::string output = "ERR|Timed out waiting for console registration reply";
    } holder;

    std::string result;
    ChiakiRegist regist{};
    ChiakiErrorCode err = chiaki_regist_start(
        &regist,
        &log,
        &info,
        [](ChiakiRegistEvent* event, void* user) {
            auto* h = static_cast<RegistResultHolder*>(user);
            std::lock_guard<std::mutex> lk(h->mtx);
            if (event->type == CHIAKI_REGIST_EVENT_TYPE_FINISHED_SUCCESS && event->registered_host) {
                std::string registKey = boundedString(event->registered_host->rp_regist_key);
                std::string rpKeyHex = toHex(event->registered_host->rp_key, sizeof(event->registered_host->rp_key));
                std::string mac = extractHostMac(*event->registered_host);
                std::string nickname = extractHostNickname(*event->registered_host);
                h->output = "OK|" + registKey + "|" + rpKeyHex + "|" + mac + "|" + nickname;
                h->finished = true;
                h->cv.notify_all();
            } else if (event->type == CHIAKI_REGIST_EVENT_TYPE_FINISHED_FAILED) {
                h->output = "ERR|Console rejected PIN or PSN Account ID";
                h->finished = true;
                h->cv.notify_all();
            } else if (event->type == CHIAKI_REGIST_EVENT_TYPE_FINISHED_CANCELED) {
                h->output = "ERR|Console registration canceled";
                h->finished = true;
                h->cv.notify_all();
            }
        },
        &holder
    );

    if (err == CHIAKI_ERR_SUCCESS) {
        {
            std::unique_lock<std::mutex> lk(holder.mtx);
            holder.cv.wait_for(lk, std::chrono::seconds(25), [&holder] { return holder.finished; });
            result = holder.output;
        }
        chiaki_regist_stop(&regist);
        chiaki_regist_fini(&regist);
    } else {
        result = std::string("ERR|chiaki_regist_start failed: ") + chiaki_error_string(err);
    }

    env->ReleaseStringUTFChars(jHostIp, hostIp);
    return env->NewStringUTF(result.c_str());
}

JNIEXPORT jlong JNICALL
Java_com_example_hardware_ChiakiNativeBridge_nativeStartSession(
    JNIEnv* env,
    jobject /*thiz*/,
    jstring jStationId,
    jstring jHostIp,
    jboolean jIsPs5,
    jstring jRegistKeyHex,
    jstring jRpKeyHex,
    jboolean jUseHevc,
    jint jWidth,
    jint jHeight,
    jint jFps,
    jint jBitrateKbps,
    jobject jAudioOutput,
    jobject jEventListener
) {
    auto* ctx = new CrownChiakiSessionContext();

    const char* stationIdStr = env->GetStringUTFChars(jStationId, nullptr);
    const char* hostIp = env->GetStringUTFChars(jHostIp, nullptr);
    const char* registKeyStr = env->GetStringUTFChars(jRegistKeyHex, nullptr);
    const char* rpKeyStr = env->GetStringUTFChars(jRpKeyHex, nullptr);

    ctx->stationId = stationIdStr ? stationIdStr : "";
    ctx->videoWidth = static_cast<int>(jWidth);
    ctx->videoHeight = static_cast<int>(jHeight);
    ctx->videoMime = (jUseHevc == JNI_TRUE) ? "video/hevc" : "video/avc";

    // Cache AudioOutput & EventListener JNI global references + method IDs
    if (jAudioOutput) {
        ctx->audioOutputRef = env->NewGlobalRef(jAudioOutput);
        jclass audioCls = env->GetObjectClass(jAudioOutput);
        if (audioCls) {
            ctx->audioConfigureMethod = env->GetMethodID(audioCls, "configure", "(II)V");
            ctx->audioWritePcmMethod = env->GetMethodID(audioCls, "writePcm16", "([SI)V");
            env->DeleteLocalRef(audioCls);
        }
    }
    if (jEventListener) {
        ctx->eventListenerRef = env->NewGlobalRef(jEventListener);
        jclass listenerCls = env->GetObjectClass(jEventListener);
        if (listenerCls) {
            ctx->onConnectedMethod = env->GetMethodID(listenerCls, "onSessionConnected", "(Ljava/lang/String;)V");
            ctx->onQuitMethod = env->GetMethodID(listenerCls, "onSessionQuit", "(Ljava/lang/String;Ljava/lang/String;)V");
            ctx->onVideoStatsMethod = env->GetMethodID(listenerCls, "onVideoStats", "(Ljava/lang/String;IZ)V");
            env->DeleteLocalRef(listenerCls);
        }
    }

    chiaki_log_init(&ctx->log, CHIAKI_LOG_ALL & ~CHIAKI_LOG_VERBOSE, onChiakiAndroidLog, nullptr);

    ChiakiConnectInfo connectInfo{};
    connectInfo.ps5 = (jIsPs5 == JNI_TRUE);
    connectInfo.host = hostIp;
    std::memset(connectInfo.regist_key, 0, sizeof(connectInfo.regist_key));
    if (registKeyStr) {
        std::strncpy(connectInfo.regist_key, registKeyStr, sizeof(connectInfo.regist_key) - 1);
    }

    auto morningBytes = fromHex(rpKeyStr ? rpKeyStr : "");
    std::memset(connectInfo.morning, 0, sizeof(connectInfo.morning));
    if (morningBytes.size() >= sizeof(connectInfo.morning)) {
        std::memcpy(connectInfo.morning, morningBytes.data(), sizeof(connectInfo.morning));
    }

    connectInfo.video_profile.width = static_cast<unsigned int>(jWidth);
    connectInfo.video_profile.height = static_cast<unsigned int>(jHeight);
    connectInfo.video_profile.max_fps = static_cast<unsigned int>(jFps);
    connectInfo.video_profile.bitrate = static_cast<unsigned int>(jBitrateKbps);
    connectInfo.video_profile.codec = (jUseHevc == JNI_TRUE) ? CHIAKI_CODEC_H265 : CHIAKI_CODEC_H264;
    if constexpr (HasAutoDowngrade<ChiakiConnectInfo>::value) {
        connectInfo.video_profile_auto_downgrade = true;
    }

    ChiakiErrorCode err = chiaki_session_init(&ctx->session, &connectInfo, &ctx->log);

    env->ReleaseStringUTFChars(jStationId, stationIdStr);
    env->ReleaseStringUTFChars(jHostIp, hostIp);
    env->ReleaseStringUTFChars(jRegistKeyHex, registKeyStr);
    env->ReleaseStringUTFChars(jRpKeyHex, rpKeyStr);

    if (err != CHIAKI_ERR_SUCCESS) {
        LOGE("chiaki_session_init failed: %s", chiaki_error_string(err));
        ctx->releaseJniRefs(env);
        delete ctx;
        return 0L;
    }

    // Bind Video, Opus Audio Decoder -> AudioSink, and Session Event callbacks
    bindVideoSampleCallback(&ctx->session, ctx);
    chiaki_session_set_event_cb(&ctx->session, onSessionEvent, ctx);

    chiaki_opus_decoder_init(&ctx->opusDecoder, &ctx->log);
    ctx->opusInitialized = true;
    chiaki_opus_decoder_set_cb(&ctx->opusDecoder, onAudioSettings, onAudioFrame, ctx);
    ChiakiAudioSink audioSink{};
    chiaki_opus_decoder_get_sink(&ctx->opusDecoder, &audioSink);
    chiaki_session_set_audio_sink(&ctx->session, &audioSink);

    ctx->running.store(true);
    err = chiaki_session_start(&ctx->session);
    if (err != CHIAKI_ERR_SUCCESS) {
        LOGE("chiaki_session_start failed: %s", chiaki_error_string(err));
        ctx->running.store(false);
        chiaki_session_fini(&ctx->session);
        if (ctx->opusInitialized) {
            chiaki_opus_decoder_fini(&ctx->opusDecoder);
            ctx->opusInitialized = false;
        }
        ctx->releaseJniRefs(env);
        delete ctx;
        return 0L;
    }
    return reinterpret_cast<jlong>(ctx);
}

JNIEXPORT void JNICALL
Java_com_example_hardware_ChiakiNativeBridge_nativeSetSurface(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong jHandle,
    jobject jSurface
) {
    if (jHandle == 0L) return;
    auto* ctx = reinterpret_cast<CrownChiakiSessionContext*>(jHandle);
    std::lock_guard<std::mutex> lock(ctx->mutex);
    if (ctx->window) {
        ctx->releaseCodecLocked();
        ANativeWindow_release(ctx->window);
        ctx->window = nullptr;
    }
    if (jSurface) {
        ctx->window = ANativeWindow_fromSurface(env, jSurface);
        if (ctx->window) {
            ctx->configureCodecLocked();
        }
    }
}

JNIEXPORT void JNICALL
Java_com_example_hardware_ChiakiNativeBridge_nativeSetControllerState(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong jHandle,
    jint buttons,
    jint l2,
    jint r2,
    jshort leftX,
    jshort leftY,
    jshort rightX,
    jshort rightY,
    jboolean touch1Active,
    jint touch1Id,
    jint touch1X,
    jint touch1Y,
    jboolean touch2Active,
    jint touch2Id,
    jint touch2X,
    jint touch2Y
) {
    if (jHandle == 0L) return;
    auto* ctx = reinterpret_cast<CrownChiakiSessionContext*>(jHandle);
    if (!ctx->running.load()) return;

    ChiakiControllerState st{};
    chiaki_controller_state_set_idle(&st);
    st.buttons = static_cast<uint32_t>(buttons);
    st.l2_state = static_cast<uint8_t>(l2 & 0xFF);
    st.r2_state = static_cast<uint8_t>(r2 & 0xFF);
    st.left_x = leftX;
    st.left_y = leftY;
    st.right_x = rightX;
    st.right_y = rightY;

    if (touch1Active == JNI_TRUE) {
        st.touches[0].id = static_cast<int8_t>(touch1Id & 0x7F);
        st.touches[0].x = static_cast<uint16_t>(touch1X);
        st.touches[0].y = static_cast<uint16_t>(touch1Y);
    }
    if (touch2Active == JNI_TRUE) {
        st.touches[1].id = static_cast<int8_t>(touch2Id & 0x7F);
        st.touches[1].x = static_cast<uint16_t>(touch2X);
        st.touches[1].y = static_cast<uint16_t>(touch2Y);
    }

    chiaki_session_set_controller_state(&ctx->session, &st);
}

JNIEXPORT jboolean JNICALL
Java_com_example_hardware_ChiakiNativeBridge_nativeSendStandby(
    JNIEnv* /*env*/,
    jobject /*thiz*/,
    jlong jHandle
) {
    if (jHandle == 0L) return JNI_FALSE;
    auto* ctx = reinterpret_cast<CrownChiakiSessionContext*>(jHandle);
    if (!ctx->running.load()) return JNI_FALSE;
    return chiaki_session_goto_bed(&ctx->session) == CHIAKI_ERR_SUCCESS ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_hardware_ChiakiNativeBridge_nativeStopSession(
    JNIEnv* env,
    jobject /*thiz*/,
    jlong jHandle
) {
    if (jHandle == 0L) return;
    auto* ctx = reinterpret_cast<CrownChiakiSessionContext*>(jHandle);
    ctx->running.store(false);
    chiaki_session_stop(&ctx->session);
    chiaki_session_join(&ctx->session);
    chiaki_session_fini(&ctx->session);
    if (ctx->opusInitialized) {
        chiaki_opus_decoder_fini(&ctx->opusDecoder);
        ctx->opusInitialized = false;
    }
    ctx->releaseJniRefs(env);
    delete ctx;
}

} // extern "C"
