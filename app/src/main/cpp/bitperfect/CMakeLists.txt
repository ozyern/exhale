# Exclusive, mixer-free output to a DAC (see playback/audio/bitperfect).
include(FetchContent)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
find_library(log-lib log)

# Only JNI is public: the static libraries' symbols must neither keep unused code alive nor leak.
set(EXPORTS "${CMAKE_CURRENT_SOURCE_DIR}/exports.map")
function(exhale_output_library target)
    target_compile_options(${target} PRIVATE -O2 -Wall -Wextra -fvisibility=hidden)
    target_link_options(${target} PRIVATE
        "-Wl,-z,max-page-size=16384" "-Wl,--gc-sections" "-Wl,--version-script,${EXPORTS}")
    set_property(TARGET ${target} APPEND PROPERTY LINK_DEPENDS "${EXPORTS}")
endfunction()

# AAudio exclusive streams through Oboe (Apache-2.0), with its converters compiled out: a stream
# that would need converting is one this library rejects.
set(OBOE_DISABLE_CONVERSION ON CACHE BOOL "" FORCE)
FetchContent_Declare(oboe
    URL https://github.com/google/oboe/archive/refs/tags/1.11.0.tar.gz
    URL_HASH SHA256=0ccf2110640a2b4489f1c93a404f2978656b434d8c5dc9cb6258f9cc95c79b15)
FetchContent_MakeAvailable(oboe)

add_library(exhale_exclusive SHARED exclusive_output.cpp)
target_link_libraries(exhale_exclusive PRIVATE oboe ${log-lib})
exhale_output_library(exhale_exclusive)

# A USB Audio Class driver on libusb (LGPL-2.1), so a DAC streams without Android's mixer on any
# Android version. Built from the source list and config.h the release ships for Android.
FetchContent_Declare(libusb
    URL https://github.com/libusb/libusb/releases/download/v1.0.27/libusb-1.0.27.tar.bz2
        https://downloads.sourceforge.net/project/libusb/libusb-1.0/libusb-1.0.27/libusb-1.0.27.tar.bz2
    URL_HASH SHA256=ffaa41d741a8a3bee244ac8e54a72ea05bf2879663c098c82fc5757853441575)
FetchContent_MakeAvailable(libusb)
set(USB "${libusb_SOURCE_DIR}/libusb")
add_library(exhale_libusb STATIC
    ${USB}/core.c ${USB}/descriptor.c ${USB}/hotplug.c ${USB}/io.c ${USB}/sync.c ${USB}/strerror.c
    ${USB}/os/linux_usbfs.c ${USB}/os/events_posix.c ${USB}/os/threads_posix.c ${USB}/os/linux_netlink.c)
target_include_directories(exhale_libusb PRIVATE ${libusb_SOURCE_DIR}/android ${USB}/os PUBLIC ${USB})
target_compile_options(exhale_libusb PRIVATE -O2 -fvisibility=hidden -pthread -w)
set_target_properties(exhale_libusb PROPERTIES POSITION_INDEPENDENT_CODE ON)

add_library(exhale_usb SHARED usb_transport.cpp)
target_link_libraries(exhale_usb PRIVATE exhale_libusb ${log-lib})
exhale_output_library(exhale_usb)
