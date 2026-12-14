cmake_minimum_required(VERSION 3.21)

# Single source of truth for the version: the VERSION file in the repo root.
file(READ "${CMAKE_CURRENT_SOURCE_DIR}/VERSION" AUDCALC_VERSION_RAW)
string(STRIP "${AUDCALC_VERSION_RAW}" AUDCALC_VERSION_STRING)
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/VERSION")

project(audcalc VERSION ${AUDCALC_VERSION_STRING} LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
set(CMAKE_AUTOMOC ON)
set(CMAKE_AUTORCC ON)
set(CMAKE_EXPORT_COMPILE_COMMANDS ON)

if(NOT CMAKE_BUILD_TYPE AND NOT CMAKE_CONFIGURATION_TYPES)
    set(CMAKE_BUILD_TYPE Release CACHE STRING "Build type" FORCE)
endif()

find_package(Qt6 6.4 REQUIRED COMPONENTS Widgets Network Sql OpenGLWidgets Concurrent Test
             OPTIONAL_COMPONENTS DBus)

# ---- libmpv -----------------------------------------------------------------
add_library(audcalc_mpv INTERFACE)
if(WIN32)
    set(MPV_ROOT "" CACHE PATH "Folder with include/mpv/client.h and the libmpv import library")
    find_path(MPV_INCLUDE_DIR mpv/client.h
        HINTS "${MPV_ROOT}/include" "$ENV{MPV_ROOT}/include")
    find_library(MPV_LIBRARY NAMES mpv libmpv mpv-2 libmpv-2
        HINTS "${MPV_ROOT}" "${MPV_ROOT}/lib" "$ENV{MPV_ROOT}" "$ENV{MPV_ROOT}/lib")
    if(NOT MPV_INCLUDE_DIR OR NOT MPV_LIBRARY)
        message(FATAL_ERROR "libmpv not found. Pass -DMPV_ROOT=<libmpv dev folder>.")
    endif()
    target_include_directories(audcalc_mpv INTERFACE "${MPV_INCLUDE_DIR}")
    target_link_libraries(audcalc_mpv INTERFACE "${MPV_LIBRARY}")
else()
    find_package(PkgConfig REQUIRED)
    pkg_check_modules(MPV REQUIRED IMPORTED_TARGET mpv)
    target_link_libraries(audcalc_mpv INTERFACE PkgConfig::MPV)
endif()

# ---- Sources ----------------------------------------------------------------
set(AUDCALC_SOURCES
    src/main.cpp
    src/core/Track.hpp
    src/core/StreamInfo.hpp
    src/core/DownloadFormats.hpp
    src/core/Translator.hpp      src/core/Translator.cpp
    src/core/DownloadManager.hpp src/core/DownloadManager.cpp
    src/core/ToolsManager.hpp    src/core/ToolsManager.cpp
    src/core/UpdateChecker.hpp   src/core/UpdateChecker.cpp
    src/core/ConfigManager.hpp   src/core/ConfigManager.cpp
    src/core/DatabaseManager.hpp src/core/DatabaseManager.cpp
    src/core/QueueManager.hpp    src/core/QueueManager.cpp
    src/core/ThemeManager.h      src/core/ThemeManager.cpp
    src/engine/MpvEngine.hpp          src/engine/MpvEngine.cpp
    src/engine/MpvVideoWidget.hpp     src/engine/MpvVideoWidget.cpp
    src/engine/YtDlpEngine.hpp        src/engine/YtDlpEngine.cpp
    src/engine/PlaybackController.hpp src/engine/PlaybackController.cpp
    src/providers/IProvider.hpp
    src/providers/TrackMatcher.hpp       src/providers/TrackMatcher.cpp
    src/providers/ContentFilter.hpp      src/providers/ContentFilter.cpp
    src/providers/YouTubeMusicProvider.hpp src/providers/YouTubeMusicProvider.cpp
    src/providers/YouTubeProvider.hpp    src/providers/YouTubeProvider.cpp
    src/providers/SoundCloudProvider.hpp src/providers/SoundCloudProvider.cpp
    src/providers/ArchiveOrgProvider.hpp src/providers/ArchiveOrgProvider.cpp
    src/providers/QuranAudioProvider.hpp src/providers/QuranAudioProvider.cpp
    src/providers/SuggestionsManager.hpp src/providers/SuggestionsManager.cpp
    src/providers/SpotifyProvider.hpp    src/providers/SpotifyProvider.cpp
    src/providers/SearchAggregator.hpp   src/providers/SearchAggregator.cpp
    src/ui/UiUtils.hpp
    src/ui/Notice.hpp
    src/ui/DownloadButton.hpp         src/ui/DownloadButton.cpp
    src/ui/DownloadsView.hpp          src/ui/DownloadsView.cpp
    src/ui/PlaylistDownloadDialog.hpp src/ui/PlaylistDownloadDialog.cpp
    src/ui/MergePlaylistsDialog.hpp   src/ui/MergePlaylistsDialog.cpp
    src/ui/CoverLoader.hpp     src/ui/CoverLoader.cpp
    src/ui/HomeView.hpp        src/ui/HomeView.cpp
    src/ui/QuranAudioView.hpp  src/ui/QuranAudioView.cpp
    src/ui/MainWindow.hpp      src/ui/MainWindow.cpp
    src/ui/SearchView.hpp      src/ui/SearchView.cpp
    src/ui/LibraryView.hpp     src/ui/LibraryView.cpp
    src/ui/QueuePanel.hpp      src/ui/QueuePanel.cpp
    src/ui/PlayerBar.hpp       src/ui/PlayerBar.cpp
    src/ui/NowPlayingView.hpp  src/ui/NowPlayingView.cpp
    src/ui/SettingsDialog.hpp  src/ui/SettingsDialog.cpp
    src/ui/EqualizerDialog.hpp src/ui/EqualizerDialog.cpp
    src/ui/MprisService.hpp    src/ui/MprisService.cpp
    resources/resources.qrc
)

qt_add_executable(audcalc WIN32 ${AUDCALC_SOURCES})

target_include_directories(audcalc PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/src")
target_compile_definitions(audcalc PRIVATE
    AUDCALC_VERSION="${AUDCALC_VERSION_STRING}"
    QT_DISABLE_DEPRECATED_BEFORE=0x060400
    QT_NO_CAST_TO_ASCII)

target_link_libraries(audcalc PRIVATE
    Qt6::Widgets Qt6::Network Qt6::Sql Qt6::OpenGLWidgets Qt6::Concurrent
    audcalc_mpv)

if(UNIX AND NOT APPLE AND TARGET Qt6::DBus)
    target_link_libraries(audcalc PRIVATE Qt6::DBus)
    target_compile_definitions(audcalc PRIVATE AUDCALC_HAS_DBUS=1)
endif()

if(MSVC)
    target_compile_options(audcalc PRIVATE /W4 /permissive- /utf-8)
else()
    target_compile_options(audcalc PRIVATE -Wall -Wextra -Wpedantic)
endif()

# ---- Install ----------------------------------------------------------------
include(GNUInstallDirs)
install(TARGETS audcalc RUNTIME DESTINATION ${CMAKE_INSTALL_BINDIR})
if(UNIX AND NOT APPLE)
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/packaging/linux/audcalc.desktop")
        install(FILES packaging/linux/audcalc.desktop
                DESTINATION ${CMAKE_INSTALL_DATADIR}/applications)
    endif()
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/resources/icons/audcalc.svg")
        install(FILES resources/icons/audcalc.svg
                DESTINATION ${CMAKE_INSTALL_DATADIR}/icons/hicolor/scalable/apps)
    endif()
endif()

# ---- Tests ------------------------------------------------------------------
enable_testing()
qt_add_executable(audcalc_tests
    tests/test_v4_core.hpp tests/test_v4_core.cpp
    src/core/Track.hpp
    src/core/ConfigManager.hpp   src/core/ConfigManager.cpp
    src/core/DatabaseManager.hpp src/core/DatabaseManager.cpp
    src/core/ThemeManager.h      src/core/ThemeManager.cpp
    src/providers/IProvider.hpp
    src/providers/ArchiveOrgProvider.hpp src/providers/ArchiveOrgProvider.cpp
    src/providers/QuranAudioProvider.hpp src/providers/QuranAudioProvider.cpp
    src/providers/SuggestionsManager.hpp src/providers/SuggestionsManager.cpp
    resources/resources.qrc
)
target_include_directories(audcalc_tests PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/src")
target_compile_definitions(audcalc_tests PRIVATE
    AUDCALC_VERSION="${AUDCALC_VERSION_STRING}"
    QT_DISABLE_DEPRECATED_BEFORE=0x060400
    QT_NO_CAST_TO_ASCII)
target_link_libraries(audcalc_tests PRIVATE
    Qt6::Widgets Qt6::Network Qt6::Sql Qt6::Test)
add_test(NAME audcalc_v4_core COMMAND audcalc_tests)
