
#include <jni.h>

extern "C"
JNIEXPORT jstring JNICALL
Java_com_akbar_blackmidiplayer_MainActivity_nativeStatus(
    JNIEnv* env,
    jobject
) {
    return env->NewStringUTF(
        "Black MIDI C++ Engine V5.0 Ready"
    );
}
