// The ncnn release was built with a newer NDK, whose libc++ exports this hash. NDK 28 lacks it.
// Only ncnn's own hash tables call it, so any good, consistent hash is right.
#include <cstddef>
#include <cstdint>
#include <cstring>
namespace std { inline namespace __ndk1 {
__attribute__((visibility("hidden"))) size_t __hash_memory(const void *p, size_t n) noexcept {
    const unsigned char *s = (const unsigned char *) p; uint64_t h = 14695981039346656037ull ^ n;
    while (n >= 8) { uint64_t v; memcpy(&v, s, 8); h = (h ^ v) * 0x9E3779B97F4A7C15ull; h ^= h >> 32; s += 8; n -= 8; }
    while (n--) h = (h ^ *s++) * 1099511628211ull;
    return (size_t) (h ^ (h >> 29));
}
} }
