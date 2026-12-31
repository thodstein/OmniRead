// OmniRead native core (JNI/NDK): deterministic murmur3 hashing and cosine
// similarity for local AI/search.
#include <cmath>
#include <cstdint>
#include <cstring>
#include <jni.h>

static inline uint32_t rotl32(uint32_t x, int8_t r) {
  return (x << r) | (x >> (32 - r));
}

static uint32_t murmur3_32(const uint8_t *data, size_t len, uint32_t seed) {
  const uint32_t c1 = 0xcc9e2d51u;
  const uint32_t c2 = 0x1b873593u;
  uint32_t h1 = seed;
  const size_t nblocks = len / 4;
  for (size_t i = 0; i < nblocks; i++) {
    uint32_t k1;
    std::memcpy(&k1, data + i * 4, 4);
    k1 *= c1;
    k1 = rotl32(k1, 15);
    k1 *= c2;
    h1 ^= k1;
    h1 = rotl32(h1, 13);
    h1 = h1 * 5u + 0xe6546b64u;
  }
  const uint8_t *tail = data + nblocks * 4;
  uint32_t k1 = 0;
  switch (len & 3) {
  case 3:
    k1 ^= static_cast<uint32_t>(tail[2]) << 16; // fallthrough
  case 2:
    k1 ^= static_cast<uint32_t>(tail[1]) << 8; // fallthrough
  case 1:
    k1 ^= static_cast<uint32_t>(tail[0]);
    k1 *= c1;
    k1 = rotl32(k1, 15);
    k1 *= c2;
    h1 ^= k1;
  }
  h1 ^= static_cast<uint32_t>(len);
  h1 ^= h1 >> 16;
  h1 *= 0x85ebca6bu;
  h1 ^= h1 >> 13;
  h1 *= 0xc2b2ae35u;
  h1 ^= h1 >> 16;
  return h1;
}

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_omniread_app_nativebridge_NativeBridge_version(JNIEnv *env, jobject) {
  return env->NewStringUTF("omniread-native/1.0 (NDK JNI, murmur3 + cosine)");
}

JNIEXPORT jint JNICALL Java_com_omniread_app_nativebridge_NativeBridge_murmur3(
    JNIEnv *env, jobject, jbyteArray data, jint seed) {
  if (data == nullptr)
    return static_cast<jint>(
        murmur3_32(nullptr, 0, static_cast<uint32_t>(seed)));
  jsize len = env->GetArrayLength(data);
  jbyte *bytes = env->GetByteArrayElements(data, nullptr);
  uint32_t h =
      murmur3_32(reinterpret_cast<const uint8_t *>(bytes),
                 static_cast<size_t>(len), static_cast<uint32_t>(seed));
  env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
  return static_cast<jint>(h);
}

JNIEXPORT jfloat JNICALL Java_com_omniread_app_nativebridge_NativeBridge_cosine(
    JNIEnv *env, jobject, jfloatArray a, jfloatArray b) {
  if (a == nullptr || b == nullptr)
    return 0.0f;
  jsize na = env->GetArrayLength(a);
  jsize nb = env->GetArrayLength(b);
  if (na == 0 || na != nb)
    return 0.0f;
  jfloat *pa = env->GetFloatArrayElements(a, nullptr);
  jfloat *pb = env->GetFloatArrayElements(b, nullptr);
  double dot = 0.0, sa = 0.0, sb = 0.0;
  for (jsize i = 0; i < na; i++) {
    double x = pa[i];
    double y = pb[i];
    dot += x * y;
    sa += x * x;
    sb += y * y;
  }
  env->ReleaseFloatArrayElements(a, pa, JNI_ABORT);
  env->ReleaseFloatArrayElements(b, pb, JNI_ABORT);
  if (sa <= 0.0 || sb <= 0.0)
    return 0.0f;
  return static_cast<jfloat>(dot / (std::sqrt(sa) * std::sqrt(sb)));
}

} // extern "C"
