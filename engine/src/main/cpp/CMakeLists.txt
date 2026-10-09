cmake_minimum_required(VERSION 3.22.1)
project(larkengine CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Biner PDFium diunduh + diverifikasi SHA-256 oleh third_party/ambil-pdfium.ps1.
set(PDFIUM_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../third_party/pdfium)
if(NOT EXISTS ${PDFIUM_DIR}/${ANDROID_ABI}/libpdfium.so)
    message(FATAL_ERROR "PDFium untuk ${ANDROID_ABI} belum ada. Jalankan engine/third_party/ambil-pdfium.ps1")
endif()

add_library(pdfium SHARED IMPORTED)
set_target_properties(pdfium PROPERTIES IMPORTED_LOCATION ${PDFIUM_DIR}/${ANDROID_ABI}/libpdfium.so)

add_library(larkengine SHARED lark_engine.cpp)
target_include_directories(larkengine PRIVATE ${PDFIUM_DIR}/include)
# Pengerasan: NDK sudah memasang _FORTIFY_SOURCE, RELRO penuh, dan noexecstack.
target_compile_options(larkengine PRIVATE
        -Wall -Wextra -Werror
        -fstack-protector-strong
        -fvisibility=hidden)
# Play mewajibkan segmen ELF rata 16 KB (NDK 28 sudah bawaan; ditulis eksplisit).
target_link_options(larkengine PRIVATE -Wl,-z,max-page-size=16384)
target_link_libraries(larkengine PRIVATE pdfium log)
