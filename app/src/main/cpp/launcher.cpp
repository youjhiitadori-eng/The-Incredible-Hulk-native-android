// JNI bridge: menyiapkan environment untuk box64 + wine dan utilitas file.
// Proses sebenarnya dijalankan dari Java via Runtime.exec().
#include <jni.h>
#include <android/log.h>
#include <dirent.h>
#include <sys/stat.h>
#include <string>
#include <vector>

#define TAG "HulkLauncher"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

static std::string toStr(JNIEnv *env, jstring s) {
    const char *c = env->GetStringUTFChars(s, nullptr);
    std::string r(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return r;
}

static int chmodRec(const std::string &p) {
    struct stat st;
    if (lstat(p.c_str(), &st) != 0) return -1;
    if (S_ISLNK(st.st_mode)) return 0;
    chmod(p.c_str(), 0755);
    if (S_ISDIR(st.st_mode)) {
        DIR *d = opendir(p.c_str());
        if (!d) return -1;
        while (dirent *e = readdir(d)) {
            std::string n = e->d_name;
            if (n == "." || n == "..") continue;
            chmodRec(p + "/" + n);
        }
        closedir(d);
    }
    return 0;
}

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_hulk_launcher_MainActivity_nativeInfo(JNIEnv *env, jobject) {
#if defined(__aarch64__)
    return env->NewStringUTF("liblauncher ok (arm64-v8a)");
#else
    return env->NewStringUTF("liblauncher: ABI tidak didukung, butuh arm64-v8a");
#endif
}

JNIEXPORT jint JNICALL
Java_com_hulk_launcher_MainActivity_chmodRecursive(JNIEnv *env, jobject, jstring path) {
    return chmodRec(toStr(env, path));
}

// Mengembalikan array "KEY=VALUE" untuk Runtime.exec(cmd, env, dir)
JNIEXPORT jobjectArray JNICALL
Java_com_hulk_launcher_MainActivity_buildEnv(JNIEnv *env, jobject, jstring jFiles, jstring jNative) {
    std::string files = toStr(env, jFiles);
    std::string rootfs = files + "/rootfs";
    std::string wine = rootfs + "/wine";
    std::string tmp = files + "/tmp";
    mkdir(tmp.c_str(), 0755);
    mkdir((files + "/home").c_str(), 0755);
    mkdir((files + "/prefix").c_str(), 0755);

    std::string ld = wine + "/lib:" + wine + "/lib/wine/x86_64-unix:" + wine + "/lib/wine/i386-unix:" +
                     rootfs + "/lib/x86_64-linux-gnu:" + rootfs + "/usr/lib/x86_64-linux-gnu:" +
                     rootfs + "/lib32:" + rootfs + "/usr/lib/i386-linux-gnu";

    std::vector<std::string> v = {
        "HOME=" + files + "/home",
        "TMPDIR=" + tmp,
        "XDG_RUNTIME_DIR=" + tmp,
        "PATH=/system/bin:/system/xbin:" + wine + "/bin",
        "LANG=en_US.UTF-8",
        "DISPLAY=:0",
        "WINEPREFIX=" + files + "/prefix",
        "WINEDEBUG=-all",
        "WINEDLLOVERRIDES=winemenubuilder.exe=d;mscoree=d;mshtml=d",
        "BOX64_LD_LIBRARY_PATH=" + ld,
        "BOX64_PATH=" + wine + "/bin",
        "BOX64_DYNAREC=1",
        "BOX64_LOG=1",
        "BOX64_NOBANNER=0",
    };
    LOGI("env built, %zu vars", v.size());

    jclass sc = env->FindClass("java/lang/String");
    jobjectArray arr = env->NewObjectArray((jsize) v.size(), sc, nullptr);
    for (size_t i = 0; i < v.size(); i++)
        env->SetObjectArrayElement(arr, (jsize) i, env->NewStringUTF(v[i].c_str()));
    return arr;
}

}
