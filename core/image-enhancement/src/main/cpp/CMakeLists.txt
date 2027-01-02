cmake_minimum_required(VERSION 3.22)
project(image_enhancement CXX)
set(CMAKE_CXX_STANDARD 17)

# The official prebuilt ncnn, as building it takes long. Shared by every ABI, so configuring them at once must take turns.
set(NCNN_NAME ncnn-20261020-android-vulkan)
set(NCNN_SHA256 6e0c5f9b397faf32b923de2ef6210af9bf375851869dceff06a8005331981086)
file(MAKE_DIRECTORY ${NCNN_CACHE_DIR})
file(LOCK ${NCNN_CACHE_DIR} DIRECTORY GUARD PROCESS TIMEOUT 600)
if (NOT EXISTS ${NCNN_CACHE_DIR}/${NCNN_NAME}.extracted)
    file(DOWNLOAD https://github.com/Tencent/ncnn/releases/download/20261020/${NCNN_NAME}.zip
        ${NCNN_CACHE_DIR}/${NCNN_NAME}.zip EXPECTED_HASH SHA256=${NCNN_SHA256} TLS_VERIFY ON)
    file(ARCHIVE_EXTRACT INPUT ${NCNN_CACHE_DIR}/${NCNN_NAME}.zip DESTINATION ${NCNN_CACHE_DIR})
    file(TOUCH ${NCNN_CACHE_DIR}/${NCNN_NAME}.extracted)
endif ()
file(LOCK ${NCNN_CACHE_DIR} DIRECTORY RELEASE)

set(ncnn_DIR ${NCNN_CACHE_DIR}/${NCNN_NAME}/${ANDROID_ABI}/lib/cmake/ncnn)
find_package(ncnn REQUIRED)

add_library(image_enhancement SHARED enhancement.cpp hash_shim.cpp)
target_compile_options(image_enhancement PRIVATE -O3 -ffp-contract=fast -fvisibility=hidden -fopenmp)
target_link_options(image_enhancement PRIVATE -Wl,-z,max-page-size=16384 -Wl,--gc-sections -Wl,-s -fopenmp -static-openmp)
target_link_libraries(image_enhancement ncnn jnigraphics android log)
# ncnn passes on -fno-exceptions, which would turn every cancel or error here into a crash. Source options come last.
set_source_files_properties(enhancement.cpp PROPERTIES COMPILE_OPTIONS "-fexceptions")
