#pragma once

#include <QList>
#include <QString>

#include "core/Track.hpp"

namespace audcalc::filter {

// Mandatory, non-optional music filter across search, playlists, playback, and downloads.
// Detects Arabic and English music tracks, songs, music videos, remixes, instrumentals,
// albums, YouTube Music / - Topic channels, and Spotify songs while preserving Quran
// recitations, Islamic lectures, podcasts, audiobooks, news, and educational/tech content.
bool shouldHide(const QString& title);

bool isMusicMetadata(const QString& title,
                     const QString& artist = QString(),
                     const QString& album = QString(),
                     const QString& category = QString(),
                     Source source = Source::Local);

bool isMusicTrack(const Track& track);

// Unconditionally strips any music tracks from `tracks`.
QList<Track> apply(const QList<Track>& tracks);

// Localized notice shown whenever music playback or download is blocked.
QString blockedMessage();

} // namespace audcalc::filter
