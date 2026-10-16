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

# qpdf + libjpeg-turbo statis, dibangun oleh third_party/siapkan-qpdf.ps1.
set(QPDF_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../third_party/qpdf)
if(NOT EXISTS ${QPDF_DIR}/${ANDROID_ABI}/lib/libqpdf.a)
    message(FATAL_ERROR "qpdf untuk ${ANDROID_ABI} belum ada. Jalankan engine/third_party/siapkan-qpdf.ps1")
endif()
add_library(qpdf STATIC IMPORTED)
set_target_properties(qpdf PROPERTIES IMPORTED_LOCATION ${QPDF_DIR}/${ANDROID_ABI}/lib/libqpdf.a)
add_library(jpeg STATIC IMPORTED)
set_target_properties(jpeg PROPERTIES IMPORTED_LOCATION ${QPDF_DIR}/${ANDROID_ABI}/lib/libjpeg.a)

add_library(larkengine SHARED lark_engine.cpp lark_qpdf.cpp lark_redaksi.cpp lark_rapikan.cpp lark_tandatangan.cpp lark_sunting.cpp
        lark_word.cpp lark_banding.cpp)
target_include_directories(larkengine PRIVATE ${PDFIUM_DIR}/include)
# SYSTEM: peringatan dari header pihak ketiga tak ikut -Werror.
target_include_directories(larkengine SYSTEM PRIVATE ${QPDF_DIR}/include ${QPDF_DIR}/${ANDROID_ABI}/include-jpeg)
# Pengerasan: NDK sudah memasang _FORTIFY_SOURCE, RELRO penuh, dan noexecstack.
target_compile_options(larkengine PRIVATE
        -Wall -Wextra -Werror
        -fstack-protector-strong
        -fvisibility=hidden)
# Play mewajibkan segmen ELF rata 16 KB (NDK 28 sudah bawaan; ditulis eksplisit).
# --exclude-libs: simbol qpdf/libjpeg tak ikut diekspor dari liblarkengine.so.
# -Bsymbolic: typeinfo kelas qpdf (mis. QPDFExc) yang juga muncul di lark_qpdf.cpp
# tak bisa ditimpa dari luar, jadi rujukan langsung di libqpdf.a sah.
target_link_options(larkengine PRIVATE -Wl,-z,max-page-size=16384 -Wl,--exclude-libs,ALL -Wl,-Bsymbolic -Wl,--gc-sections)
target_link_libraries(larkengine PRIVATE pdfium qpdf jpeg z log)
