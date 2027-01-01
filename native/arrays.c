// Bounded JNI copies; no Java references or pinned arrays escape the call.
#include <jni.h>
int read_times(JNIEnv *e, jlongArray a, jlong *p, int cap) {
    if (!a) return -1;
    int n = (*e)->GetArrayLength(e, a);
    if (n > cap) return -1;
    (*e)->GetLongArrayRegion(e, a, 0, n, p);
    return (*e)->ExceptionCheck(e) ? -1 : n;
}
int fill(JNIEnv *e, jlongArray a, const jlong *p, int n) {
    if (!a || (*e)->GetArrayLength(e, a) < n) return 0;
    (*e)->SetLongArrayRegion(e, a, 0, n, p);
    return 1;
}
jlongArray report(JNIEnv *e, const jlong *p, int n) {
    jlongArray a = (*e)->NewLongArray(e, n);
    if (a) (*e)->SetLongArrayRegion(e, a, 0, n, p);
    return a;
}
