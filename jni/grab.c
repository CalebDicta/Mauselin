/* Mauselin: agarre exclusivo del receptor OTG (EVIOCGRAB).
 *
 * Sin NDK ni libc: syscalls crudos, .so sin dependencias.
 * Corre dentro del proceso shell de Shizuku (uid shell), que sí
 * puede abrir /dev/input/event*. Con EVIOCGRAB=1 el kernel deja
 * de entregar esos eventos a Android: el cursor ya no sale en
 * la pantalla del Samsung y las teclas no caen en el teléfono.
 * Al cerrar el fd el agarre se suelta solo.
 */
#include <jni.h>

#if defined(__aarch64__)
# define SYS_read 63
# define SYS_close 57
# define SYS_ioctl 29
# define SYS_openat 56
#elif defined(__x86_64__)
# define SYS_read 0
# define SYS_close 3
# define SYS_ioctl 16
# define SYS_openat 257
#elif defined(__arm__)
# define SYS_read 3
# define SYS_close 6
# define SYS_ioctl 54
# define SYS_openat 322
#else
# error "arquitectura no soportada"
#endif

#define AT_FDCWD (-100)
#define O_RDONLY 0
#define O_CLOEXEC 02000000
/* _IOW('E', 0x90, int) */
#define EVIOCGRAB 0x40044590UL

static long sys4(long n, long a, long b, long c, long d) {
#if defined(__aarch64__)
    register long x8 __asm__("x8") = n;
    register long x0 __asm__("x0") = a;
    register long x1 __asm__("x1") = b;
    register long x2 __asm__("x2") = c;
    register long x3 __asm__("x3") = d;
    __asm__ volatile("svc 0" : "+r"(x0)
                     : "r"(x8), "r"(x1), "r"(x2), "r"(x3) : "memory");
    return x0;
#elif defined(__x86_64__)
    long ret;
    register long r10 __asm__("r10") = d;
    __asm__ volatile("syscall" : "=a"(ret)
                     : "a"(n), "D"(a), "S"(b), "d"(c), "r"(r10)
                     : "rcx", "r11", "memory");
    return ret;
#elif defined(__arm__)
    register long r7 __asm__("r7") = n;
    register long r0 __asm__("r0") = a;
    register long r1 __asm__("r1") = b;
    register long r2 __asm__("r2") = c;
    register long r3 __asm__("r3") = d;
    __asm__ volatile("svc 0" : "+r"(r0)
                     : "r"(r7), "r"(r1), "r"(r2), "r"(r3) : "memory");
    return r0;
#endif
}

/* Abre el nodo evdev. Devuelve fd >= 0 o -errno. */
JNIEXPORT jint JNICALL
Java_com_caleb_puentehid_NativeGrab_nativeOpen(JNIEnv *env, jclass cls,
                                               jstring path) {
    (void) cls;
    const char *p = (*env)->GetStringUTFChars(env, path, 0);
    if (!p) return -1;
    long fd = sys4(SYS_openat, AT_FDCWD, (long) p,
                   O_RDONLY | O_CLOEXEC, 0);
    (*env)->ReleaseStringUTFChars(env, path, p);
    return (jint) fd;
}

/* EVIOCGRAB: grab=1 agarra en exclusiva, 0 suelta.
 * Devuelve 0 si bien o -errno (p. ej. -16 EBUSY si ya agarrado). */
JNIEXPORT jint JNICALL
Java_com_caleb_puentehid_NativeGrab_nativeGrab(JNIEnv *env, jclass cls,
                                               jint fd, jint grab) {
    (void) env; (void) cls;
    return (jint) sys4(SYS_ioctl, fd, (long) EVIOCGRAB, grab, 0);
}

/* Lectura bloqueante de eventos. Devuelve bytes o -errno. */
JNIEXPORT jint JNICALL
Java_com_caleb_puentehid_NativeGrab_nativeRead(JNIEnv *env, jclass cls,
                                               jint fd, jbyteArray buf,
                                               jint off, jint len) {
    (void) cls;
    jbyte *b = (*env)->GetByteArrayElements(env, buf, 0);
    if (!b) return -1;
    long r = sys4(SYS_read, fd, (long) (b + off), len, 0);
    (*env)->ReleaseByteArrayElements(env, buf, b, 0);
    return (jint) r;
}

JNIEXPORT jint JNICALL
Java_com_caleb_puentehid_NativeGrab_nativeClose(JNIEnv *env, jclass cls,
                                                jint fd) {
    (void) env; (void) cls;
    return (jint) sys4(SYS_close, fd, 0, 0, 0);
}

/* Lectura directa a ByteBuffer directo (2.2): el kernel escribe en la
 * memoria del buffer sin copia intermedia de GetByteArrayElements. */
JNIEXPORT jint JNICALL
Java_com_caleb_puentehid_NativeGrab_nativeReadDirect(JNIEnv *env, jclass cls,
                                                     jint fd, jobject buf,
                                                     jint off, jint len) {
    (void) cls;
    char *addr = (char *) (*env)->GetDirectBufferAddress(env, buf);
    if (!addr) return -22; /* -EINVAL: no es directo */
    long r = sys4(SYS_read, fd, (long) (addr + off), len, 0);
    return (jint) r;
}
