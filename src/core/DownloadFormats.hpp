#pragma once

#include <QList>
#include <QString>

namespace audcalc {

// Download formats offered by the UI. The key is understood by YtDlpEngine::downloadTrack.
struct DownloadFormat {
    QString key;     // "audio:<codec>" or "video:<height|best>"
    QString label;
    bool    audio;
};

inline const QList<DownloadFormat>& downloadFormats()
{
    static const QList<DownloadFormat> formats = {
        {QStringLiteral("audio:mp3"),  QStringLiteral("Audio: MP3 (320 kbps)"), true},
        {QStringLiteral("audio:m4a"),  QStringLiteral("Audio: M4A / AAC"), true},
        {QStringLiteral("audio:opus"), QStringLiteral("Audio: OPUS"), true},
        {QStringLiteral("audio:flac"), QStringLiteral("Audio: FLAC"), true},
        {QStringLiteral("video:1080"), QStringLiteral("Video: 1080p MP4"), false},
        {QStringLiteral("video:720"),  QStringLiteral("Video: 720p MP4"), false},
        {QStringLiteral("video:480"),  QStringLiteral("Video: 480p"), false},
        {QStringLiteral("video:best"), QStringLiteral("Video: Best available"), false},
    };
    return formats;
}

inline QString downloadFormatLabel(const QString& key)
{
    for (const DownloadFormat& f : downloadFormats()) {
        if (f.key == key) {
            return f.label;
        }
    }
    return key;
}

} // namespace audcalc
