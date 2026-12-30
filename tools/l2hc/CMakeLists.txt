cmake_minimum_required(VERSION 3.24)
project(hp_l2hc LANGUAGES C CXX)
if(NOT ANDROID_ABI STREQUAL "arm64-v8a")
    message(FATAL_ERROR "L2HC requires arm64-v8a")
endif()

# Test6 builds both components from pinned sources, never a prebuilt encoder.
file(SHA256 "${L2HC_ARCHIVE}" source_hash)
file(SHA256 "${L2HC_CLEANROOM}" encoder_hash)
if(NOT source_hash STREQUAL "2cfd8543aaf3ed2c270c1987598a5b02d559da1dd40073731747b7f704d24fa7"
   OR NOT encoder_hash STREQUAL "f436582d312c171f72c3fd702cbd2b702cd37feb1065d5c5f5ed77551ad5221b")
    message(FATAL_ERROR "Unrecognized CodecInjectorL2HC or clean-room source archive")
endif()
set(snapshot "CodecInjectorL2HC-557078fcd2d12ded751b5ed7c1a02b52a785fb00")
set(ROOT "${CMAKE_CURRENT_BINARY_DIR}/${snapshot}")
set(clean "l2hc-android-cleanroom-0f79e6a105c1018a8b03587c85ab3a97442ef2f9")
set(ENC "${CMAKE_CURRENT_BINARY_DIR}/${clean}")
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${L2HC_ARCHIVE}" "${L2HC_CLEANROOM}")
file(ARCHIVE_EXTRACT INPUT "${L2HC_ARCHIVE}" DESTINATION "${CMAKE_CURRENT_BINARY_DIR}"
    PATTERNS "${snapshot}/core/src/" "${snapshot}/codec-l2hc/src/"
             "${snapshot}/third_party/xz-embedded/" "${snapshot}/LICENSE" "${snapshot}/THIRD_PARTY_NOTICES.md")
file(ARCHIVE_EXTRACT INPUT "${L2HC_CLEANROOM}" DESTINATION "${CMAKE_CURRENT_BINARY_DIR}"
    PATTERNS "${clean}/l2hc-native/" "${clean}/LICENSE" "${clean}/tools/cleanroom-encoder/getparam_shim.c")
find_package(Git REQUIRED)
function(apply_local_patch dir name)
    set(patch "${CMAKE_CURRENT_SOURCE_DIR}/${name}.patch")
    set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${patch}")
    execute_process(COMMAND "${GIT_EXECUTABLE}" -c core.autocrlf=false apply --no-index "${patch}"
        WORKING_DIRECTORY "${dir}" COMMAND_ERROR_IS_FATAL ANY)
endfunction()
apply_local_patch("${ROOT}" isolate)
apply_local_patch("${ROOT}" negotiated96)
apply_local_patch("${ROOT}" optin)
apply_local_patch("${ENC}" encoder)

# HVS wrapper by 极昼D (CodecInjectorL2HC 1.0.7-L2HC-1, GPLv3). No vendor blobs.
set(HVS "${CMAKE_CURRENT_BINARY_DIR}/hvs")
function(hvs_source name digest)
    set(src "${HVS}/upstream/${name}")
    file(DOWNLOAD "https://raw.githubusercontent.com/LostMyMind/CodecInjectorL2HC/85f51876dabaf6180df101c38462825b4f1d32f6/codec-l2hc/src/main/cpp/${name}"
        "${src}" EXPECTED_HASH SHA256=${digest} TLS_VERIFY ON TIMEOUT 40)
    file(COPY_FILE "${src}" "${HVS}/${name}")
endfunction()
hvs_source(hvs_stage.cpp f7937b3f6f833ad85d88ba6b25a110460b13b9f35755a82084454f2028ad7015)
hvs_source(hvs_stage.h 6613e13edea8360a1355853da8d866d1a19ad6d0b867e74dfb0feb6cc9391883)
apply_local_patch("${HVS}" hvs)

set(CMAKE_LIBRARY_OUTPUT_DIRECTORY "${CMAKE_CURRENT_BINARY_DIR}/jniLibs/arm64-v8a")
file(MAKE_DIRECTORY "${CMAKE_LIBRARY_OUTPUT_DIRECTORY}")
add_library(l2hcV2 SHARED "${ENC}/l2hc-native/src/l2hc_native.c"
    "${ENC}/tools/cleanroom-encoder/getparam_shim.c")
target_include_directories(l2hcV2 PRIVATE "${ENC}/l2hc-native/include" "${ENC}/l2hc-native/src")
target_compile_options(l2hcV2 PRIVATE -O2 -ffp-contract=off -Wno-constant-logical-operand
    -include "${CMAKE_CURRENT_SOURCE_DIR}/encoder_config.h")
target_link_options(l2hcV2 PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,-s")
target_link_libraries(l2hcV2 PRIVATE m)
configure_file("${ENC}/LICENSE" "licenses/l2hc-android-cleanroom.txt" COPYONLY)
configure_file("${ENC}/l2hc-native/LICENSE" "licenses/l2hc-native.txt" COPYONLY)
configure_file("${ROOT}/LICENSE" "licenses/CodecInjectorL2HC.txt" COPYONLY)

set(CORE "${ROOT}/core/src/main/cpp")
set(XZ "${ROOT}/third_party/xz-embedded")
add_library(xz STATIC
    ${XZ}/linux/lib/xz/xz_crc32.c ${XZ}/linux/lib/xz/xz_crc64.c
    ${XZ}/linux/lib/xz/xz_dec_stream.c ${XZ}/linux/lib/xz/xz_dec_lzma2.c)
target_include_directories(xz PUBLIC ${XZ}/linux/include/linux ${XZ}/userspace)
target_compile_definitions(xz PUBLIC XZ_USE_CRC64 XZ_DEC_ANY_CHECK)
add_library(port_core STATIC ${CORE}/stack.cpp ${CORE}/codec_registry.cpp
    ${CORE}/factory.cpp ${CORE}/registration.cpp ${CORE}/vendor_dispatch.cpp ${CORE}/elf_symbols.cpp)
target_include_directories(port_core PUBLIC ${CORE})
target_compile_features(port_core PUBLIC cxx_std_20)
target_compile_options(port_core PRIVATE -fno-exceptions -fno-rtti -fvisibility=hidden)
target_link_libraries(port_core PUBLIC xz log dl)
add_subdirectory("${ROOT}/codec-l2hc/src/main/cpp" l2hc)
target_include_directories(codec_l2hc PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}" PUBLIC "${HVS}")
add_library(hp_l2hc SHARED codecs.cpp "${HVS}/hvs_stage.cpp")
add_dependencies(hp_l2hc l2hcV2)
target_link_options(hp_l2hc PRIVATE
    "-Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/exports.map"
    "-Wl,-z,max-page-size=16384" "-Wl,-s")
target_link_libraries(hp_l2hc PRIVATE "$<LINK_LIBRARY:WHOLE_ARCHIVE,codec_l2hc>"
    "$<LINK_LIBRARY:WHOLE_ARCHIVE,port_core>")
