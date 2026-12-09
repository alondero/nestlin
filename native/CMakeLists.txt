cmake_minimum_required(VERSION 3.16)
project(nestlin_ra_facade C)

set(CMAKE_C_STANDARD 99)
set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN YES)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

add_compile_definitions(RC_CLIENT_SUPPORTS_HASH=1)

set(RCHEEVOS_DIR ${CMAKE_CURRENT_SOURCE_DIR}/rcheevos)

set(RCHEEVOS_SOURCES
    ${RCHEEVOS_DIR}/src/rapi/rc_api_common.c
    ${RCHEEVOS_DIR}/src/rapi/rc_api_editor.c
    ${RCHEEVOS_DIR}/src/rapi/rc_api_info.c
    ${RCHEEVOS_DIR}/src/rapi/rc_api_runtime.c
    ${RCHEEVOS_DIR}/src/rapi/rc_api_user.c
    ${RCHEEVOS_DIR}/src/rc_client.c
    ${RCHEEVOS_DIR}/src/rc_client_external.c
    ${RCHEEVOS_DIR}/src/rc_compat.c
    ${RCHEEVOS_DIR}/src/rc_util.c
    ${RCHEEVOS_DIR}/src/rc_version.c
    ${RCHEEVOS_DIR}/src/rcheevos/alloc.c
    ${RCHEEVOS_DIR}/src/rcheevos/condition.c
    ${RCHEEVOS_DIR}/src/rcheevos/condset.c
    ${RCHEEVOS_DIR}/src/rcheevos/consoleinfo.c
    ${RCHEEVOS_DIR}/src/rcheevos/format.c
    ${RCHEEVOS_DIR}/src/rcheevos/lboard.c
    ${RCHEEVOS_DIR}/src/rcheevos/memref.c
    ${RCHEEVOS_DIR}/src/rcheevos/operand.c
    ${RCHEEVOS_DIR}/src/rcheevos/rc_validate.c
    ${RCHEEVOS_DIR}/src/rcheevos/richpresence.c
    ${RCHEEVOS_DIR}/src/rcheevos/runtime.c
    ${RCHEEVOS_DIR}/src/rcheevos/runtime_progress.c
    ${RCHEEVOS_DIR}/src/rcheevos/trigger.c
    ${RCHEEVOS_DIR}/src/rcheevos/value.c
    ${RCHEEVOS_DIR}/src/rhash/aes.c
    ${RCHEEVOS_DIR}/src/rhash/cdreader.c
    ${RCHEEVOS_DIR}/src/rhash/hash.c
    ${RCHEEVOS_DIR}/src/rhash/hash_disc.c
    ${RCHEEVOS_DIR}/src/rhash/hash_encrypted.c
    ${RCHEEVOS_DIR}/src/rhash/hash_rom.c
    ${RCHEEVOS_DIR}/src/rhash/hash_zip.c
    ${RCHEEVOS_DIR}/src/rhash/md5.c
)

add_library(rcheevos STATIC ${RCHEEVOS_SOURCES})

target_include_directories(rcheevos
    PUBLIC
        ${RCHEEVOS_DIR}/include
        ${RCHEEVOS_DIR}/src
        ${RCHEEVOS_DIR}/src/rcheevos
        ${RCHEEVOS_DIR}/src/rhash
        ${RCHEEVOS_DIR}/src/rapi
)

if(WIN32)
    target_link_libraries(rcheevos PUBLIC ws2_32)
endif()

set_target_properties(rcheevos PROPERTIES
    C_VISIBILITY_PRESET hidden
    VISIBILITY_INLINES_HIDDEN YES
)

set(RA_FACADE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/ra_facade)

add_library(rcheevos_facade SHARED
    ${RA_FACADE_DIR}/ra_facade.c
)

set_target_properties(rcheevos_facade PROPERTIES
    OUTPUT_NAME rcheevos_facade
    C_VISIBILITY_PRESET default
    VISIBILITY_INLINES_HIDDEN YES
    POSITION_INDEPENDENT_CODE ON
)

target_compile_definitions(rcheevos_facade PRIVATE RA_FACADE_BUILDING=1)

target_include_directories(rcheevos_facade
    PUBLIC
        ${RA_FACADE_DIR}
    PRIVATE
        ${RCHEEVOS_DIR}/include
)

target_link_libraries(rcheevos_facade PRIVATE rcheevos)

if(UNIX AND NOT APPLE AND NOT WIN32 AND NOT MSYS)
    target_link_libraries(rcheevos_facade PRIVATE dl pthread)
elseif(APPLE)
    target_link_libraries(rcheevos_facade PRIVATE pthread)
endif()

if(CMAKE_BUILD_TYPE STREQUAL "Release")
    if(MSVC)
        target_compile_options(rcheevos_facade PRIVATE /O2)
    else()
        target_compile_options(rcheevos_facade PRIVATE -O2)
    endif()
endif()
