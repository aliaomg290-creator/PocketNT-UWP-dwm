#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <jni.h>
#include <signal.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <unistd.h>

#if defined(__aarch64__)
#include <arm_neon.h>
#endif

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace {

constexpr const char* kTag = "PocketNT-JNI";

void close_fds_above(int keep_upto) {
    DIR* d = opendir("/proc/self/fd");
    if (!d) {
        for (int fd = keep_upto + 1; fd < 1024; ++fd) ::close(fd);
        return;
    }
    int dfd = dirfd(d);
    while (dirent* e = readdir(d)) {
        if (e->d_name[0] < '0' || e->d_name[0] > '9') continue;
        int fd = atoi(e->d_name);
        if (fd > keep_upto && fd != dfd) ::close(fd);
    }
    closedir(d);
}

std::string jstring_to_utf8(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out = c ? c : "";
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

void bgra_to_rgba_row(const uint32_t* src, uint32_t* dst, int count) {
    int x = 0;
#if defined(__aarch64__)
    for (; x + 4 <= count; x += 4) {
        uint8x16_t px = vld1q_u8(reinterpret_cast<const uint8_t*>(src + x));
        // BGRA [B,G,R,A] -> RGBA [R,G,B,0xFF]
        static const uint8_t tbl[16] = {2, 1, 0, 3, 6, 5, 4, 7, 10, 9, 8, 11, 14, 13, 12, 15};
        uint8x16_t sw = vqtbl1q_u8(px, vld1q_u8(tbl));
        uint32x4_t alpha = vdupq_n_u32(0xFF000000u);
        vst1q_u32(dst + x, vorrq_u32(vreinterpretq_u32_u8(sw), alpha));
    }
#endif
    for (; x < count; ++x) {
        uint32_t v = src[x];
        dst[x] = 0xFF000000u | (v & 0x0000FF00u) | ((v & 0xFFu) << 16) | ((v >> 16) & 0xFFu);
    }
}

}  // namespace

extern "C" {

JNIEXPORT jintArray JNICALL
Java_com_example_pocketnt_runtime_NativeBridge_nativeSpawnProcess(
    JNIEnv* env, jclass, jstring jexe, jobjectArray jargs, jobjectArray jenvp, jint stdin_fd) {
    std::string exe = jstring_to_utf8(env, jexe);
    std::vector<std::string> args_s;
    args_s.push_back(exe);
    if (jargs) {
        jsize n = env->GetArrayLength(jargs);
        for (jsize i = 0; i < n; ++i) {
            auto s = static_cast<jstring>(env->GetObjectArrayElement(jargs, i));
            args_s.push_back(jstring_to_utf8(env, s));
            env->DeleteLocalRef(s);
        }
    }
    std::vector<std::string> env_s;
    if (jenvp) {
        jsize n = env->GetArrayLength(jenvp);
        for (jsize i = 0; i < n; ++i) {
            auto s = static_cast<jstring>(env->GetObjectArrayElement(jenvp, i));
            env_s.push_back(jstring_to_utf8(env, s));
            env->DeleteLocalRef(s);
        }
    }
    int out_pipe[2];
    if (pipe2(out_pipe, O_CLOEXEC) != 0) return nullptr;

    std::vector<char*> argv;
    for (auto& s : args_s) argv.push_back(s.data());
    argv.push_back(nullptr);

    std::vector<char*> envp;
    for (auto& s : env_s) envp.push_back(s.data());
    envp.push_back(nullptr);

    pid_t pid = fork();
    if (pid < 0) {
        ::close(out_pipe[0]);
        ::close(out_pipe[1]);
        return nullptr;
    }
    if (pid == 0) {
        if (stdin_fd >= 0) {
            if (stdin_fd != 0) ::dup2(stdin_fd, 0);
            ::fcntl(0, F_SETFD, 0);
            ::lseek(0, 0, SEEK_SET);
        } else {
            int null_fd = ::open("/dev/null", O_RDONLY);
            if (null_fd >= 0) {
                ::dup2(null_fd, 0);
                if (null_fd > 0) ::close(null_fd);
            }
        }
        ::dup2(out_pipe[1], 1);
        ::dup2(out_pipe[1], 2);
        ::fcntl(1, F_SETFD, 0);
        ::fcntl(2, F_SETFD, 0);
        close_fds_above(2);
        if (!env_s.empty()) {
            execve(exe.c_str(), argv.data(), envp.data());
        } else {
            execv(exe.c_str(), argv.data());
        }
        __android_log_print(ANDROID_LOG_ERROR, kTag, "exec(%s) failed: %s", exe.c_str(), strerror(errno));
        _exit(127);
    }
    ::close(out_pipe[1]);
    jint res[2] = {static_cast<jint>(pid), static_cast<jint>(out_pipe[0])};
    jintArray out = env->NewIntArray(2);
    if (out) env->SetIntArrayRegion(out, 0, 2, res);
    return out;
}

JNIEXPORT jint JNICALL
Java_com_example_pocketnt_runtime_NativeBridge_nativeKillProcess(JNIEnv*, jclass, jint pid, jint sig) {
    if (pid <= 0) return -1;
    // Kill process group first if it became group leader (POCKETNT_PRIVATE_GROUP=1), then pid.
    ::kill(-pid, sig);
    return ::kill(pid, sig);
}

JNIEXPORT jint JNICALL
Java_com_example_pocketnt_runtime_NativeBridge_nativeWaitProcess(JNIEnv*, jclass, jint pid, jboolean no_hang) {
    if (pid <= 0) return -1;
    int status = 0;
    pid_t r = ::waitpid(pid, &status, no_hang ? WNOHANG : 0);
    if (r <= 0) return -1;
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_example_pocketnt_runtime_NativeBridge_nativeConnectAbstractSocket(JNIEnv* env, jclass, jstring jname) {
    std::string name = jstring_to_utf8(env, jname);
    if (name.empty()) return -1;
    int fd = ::socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0) return -1;
    sockaddr_un addr{};
    addr.sun_family = AF_UNIX;
    size_t len = std::min(name.size(), sizeof(addr.sun_path) - 2);
    memcpy(addr.sun_path + 1, name.data(), len);
    socklen_t sock_len = static_cast<socklen_t>(offsetof(sockaddr_un, sun_path) + 1 + len);
    if (::connect(fd, reinterpret_cast<sockaddr*>(&addr), sock_len) != 0) {
        ::close(fd);
        return -1;
    }
    return fd;
}

JNIEXPORT jboolean JNICALL
Java_com_example_pocketnt_runtime_NativeBridge_nativeWriteSocket(JNIEnv* env, jclass, jint fd, jbyteArray jdata) {
    if (fd < 0 || !jdata) return JNI_FALSE;
    jsize n = env->GetArrayLength(jdata);
    jbyte* ptr = env->GetByteArrayElements(jdata, nullptr);
    if (!ptr) return JNI_FALSE;
    jsize off = 0;
    bool ok = true;
    while (off < n) {
        ssize_t w = ::send(fd, ptr + off, static_cast<size_t>(n - off), MSG_NOSIGNAL);
        if (w < 0 && errno == EINTR) continue;
        if (w <= 0) {
            ok = false;
            break;
        }
        off += static_cast<jsize>(w);
    }
    env->ReleaseByteArrayElements(jdata, ptr, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL
Java_com_example_pocketnt_runtime_NativeBridge_nativeReadSocketChunk(JNIEnv* env, jclass, jint fd, jintArray jout_fd) {
    if (fd < 0) return nullptr;
    char buf[8192];
    char cmsg_buf[CMSG_SPACE(sizeof(int) * 4)]{};
    iovec iov{buf, sizeof(buf)};
    msghdr msg{};
    msg.msg_iov = &iov;
    msg.msg_iovlen = 1;
    msg.msg_control = cmsg_buf;
    msg.msg_controllen = sizeof(cmsg_buf);

    ssize_t n;
    do {
        n = ::recvmsg(fd, &msg, MSG_CMSG_CLOEXEC);
    } while (n < 0 && errno == EINTR);
    if (n <= 0) return nullptr;

    int received_fd = -1;
    for (cmsghdr* c = CMSG_FIRSTHDR(&msg); c; c = CMSG_NXTHDR(&msg, c)) {
        if (c->cmsg_level == SOL_SOCKET && c->cmsg_type == SCM_RIGHTS && c->cmsg_len >= CMSG_LEN(sizeof(int))) {
            int count = static_cast<int>((c->cmsg_len - CMSG_LEN(0)) / sizeof(int));
            int* fds = reinterpret_cast<int*>(CMSG_DATA(c));
            if (count > 0) {
                received_fd = fds[0];
                for (int i = 1; i < count; ++i) ::close(fds[i]);
            }
        }
    }
    if (jout_fd && env->GetArrayLength(jout_fd) > 0) {
        jint f = received_fd;
        env->SetIntArrayRegion(jout_fd, 0, 1, &f);
    } else if (received_fd >= 0) {
        ::close(received_fd);
    }

    jbyteArray out = env->NewByteArray(static_cast<jsize>(n));
    if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(n), reinterpret_cast<const jbyte*>(buf));
    return out;
}

JNIEXPORT void JNICALL
Java_com_example_pocketnt_runtime_NativeBridge_nativeCloseFd(JNIEnv*, jclass, jint fd) {
    if (fd >= 0) ::close(fd);
}

JNIEXPORT jlong JNICALL
Java_com_example_pocketnt_runtime_NativeBridge_nativeMapFrameBuffer(JNIEnv*, jclass, jint fd, jlong total_bytes) {
    if (fd < 0 || total_bytes <= 0) return 0;
    void* p = ::mmap(nullptr, static_cast<size_t>(total_bytes), PROT_READ, MAP_SHARED, fd, 0);
    if (p == MAP_FAILED) return 0;
    return reinterpret_cast<jlong>(p);
}

JNIEXPORT void JNICALL
Java_com_example_pocketnt_runtime_NativeBridge_nativeUnmapFrameBuffer(JNIEnv*, jclass, jlong ptr, jlong total_bytes) {
    if (ptr && total_bytes > 0) {
        ::munmap(reinterpret_cast<void*>(ptr), static_cast<size_t>(total_bytes));
    }
}

JNIEXPORT jboolean JNICALL
Java_com_example_pocketnt_runtime_NativeBridge_nativeBlitToSurface(
    JNIEnv* env, jclass, jlong ptr, jint offset_bytes, jint src_w, jint src_h, jint src_stride, jobject jsurface) {
    if (!ptr || src_w <= 0 || src_h <= 0 || src_stride < src_w * 4 || !jsurface) return JNI_FALSE;
    ANativeWindow* win = ANativeWindow_fromSurface(env, jsurface);
    if (!win) return JNI_FALSE;

    if (ANativeWindow_getWidth(win) != src_w || ANativeWindow_getHeight(win) != src_h ||
        ANativeWindow_getFormat(win) != WINDOW_FORMAT_RGBA_8888) {
        ANativeWindow_setBuffersGeometry(win, src_w, src_h, WINDOW_FORMAT_RGBA_8888);
    }

    ANativeWindow_Buffer buf{};
    if (ANativeWindow_lock(win, &buf, nullptr) != 0) {
        ANativeWindow_release(win);
        return JNI_FALSE;
    }

    const auto* src_base = reinterpret_cast<const uint8_t*>(ptr) + offset_bytes;
    auto* dst_base = static_cast<uint32_t*>(buf.bits);
    const int copy_w = std::min(src_w, buf.width);
    const int copy_h = std::min(src_h, buf.height);
    for (int y = 0; y < copy_h; ++y) {
        const auto* row_in = reinterpret_cast<const uint32_t*>(src_base + static_cast<size_t>(y) * src_stride);
        auto* row_out = dst_base + static_cast<size_t>(y) * buf.stride;
        bgra_to_rgba_row(row_in, row_out, copy_w);
    }

    ANativeWindow_unlockAndPost(win);
    ANativeWindow_release(win);
    return JNI_TRUE;
}

}  // extern "C"
