cmake_minimum_required(VERSION 3.22)
project(tanzelcore)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# arm64-v8a only - matches the dumped libil2cpp.so (ELF64 AArch64). Building
# for other ABIs would compile fine but the field/RVA ground truth and the
# ARM64 trampoline encoding only apply to this architecture.
add_library(tanzelcore SHARED
    jni_bridge.cpp
    android_base.cpp
    il2cpp-init.cpp
)

find_library(log-lib log)

target_link_libraries(tanzelcore ${log-lib})

target_include_directories(tanzelcore PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
