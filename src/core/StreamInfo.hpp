#pragma once

#include <QMetaType>
#include <QString>
#include <QStringList>

namespace audcalc {

// Direct, playable stream locations resolved by yt-dlp.
struct StreamInfo {
    QString     videoUrl;      // video stream (may also carry audio when muxed)
    QString     audioUrl;      // audio-only stream
    QStringList httpHeaders;   // "Name: value" lines, including cookies
    qint64      durationMs = 0;
    qint64      expiresAt = 0; // seconds since epoch
    bool        isLive = false;

    bool hasVideo() const { return !videoUrl.isEmpty(); }
    bool hasAudio() const { return !audioUrl.isEmpty(); }
    bool isValid() const { return hasVideo() || hasAudio(); }
};

} // namespace audcalc

Q_DECLARE_METATYPE(audcalc::StreamInfo)
