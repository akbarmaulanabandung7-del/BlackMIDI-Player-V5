
cmake_minimum_required(VERSION 3.22.1)

project(BlackMIDIPlayer)

add_library(
    blackmidi
    SHARED
    native-lib.cpp
)

find_library(
    log-lib
    log
)

target_link_libraries(
    blackmidi
    ${log-lib}
)
