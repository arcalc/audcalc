#pragma once

#include <QHash>
#include <QList>
#include <QObject>
#include <QPointer>
#include <QProcess>
#include <QString>
#include <QStringList>
#include <QUrl>

#include <functional>

#include "core/StreamInfo.hpp"
#include "core/Track.hpp"

namespace audcalc {

// Runs yt-dlp asynchronously through QProcess (the UI thread never blocks).
// Every request returns an id that can be passed to cancel(); callbacks are
// always invoked on the GUI thread and never after cancel().
class YtDlpEngine : public QObject {
    Q_OBJECT

public:
    struct InspectResult {
        QString      title;
        bool         isPlaylist = false;
        QList<Track> tracks;
    };

    using SearchCallback   = std::function<void(const QList<Track>& tracks, const QString& error)>;
    using StreamCallback   = std::function<void(const StreamInfo& info, const QString& error)>;
    using InspectCallback  = std::function<void(const InspectResult& result, const QString& error)>;
    struct DownloadProgress {
        int     percent = -1;        // -1: unknown / unchanged
        double  speedBps = -1.0;     // bytes per second, -1 unknown
        qint64  etaSec = -1;         // seconds, -1 unknown
        QString status;              // e.g. "download" or a post-processing line such as "[Merger] ..."
        QString destination;         // a file yt-dlp started writing (used to clean up cancelled downloads)
    };
    using DownloadProgressCallback = std::function<void(const DownloadProgress& progress)>;
    using DownloadCallback = std::function<void(const QString& filePath, const QString& error)>;
    using LyricsCallback   = std::function<void(const QString& text, const QString& error)>;

    explicit YtDlpEngine(QObject* parent = nullptr);
    ~YtDlpEngine() override;

    // ytsearchN: (YouTube) or scsearchN: (SoundCloud) with --dump-json --flat-playlist.
    quint64 search(Source source, const QString& query, int limit, SearchCallback callback);

    // Resolves direct audio (or video) stream URLs for a track.
    quint64 resolveStream(const Track& track, bool wantVideo, StreamCallback callback);

    // Inspects a pasted link: a single track or a playlist.
    quint64 inspectUrl(const QUrl& url, InspectCallback callback);

    // Fetches subtitles/captions (ar/en) or track description.
    quint64 fetchLyricsOrDescription(const Track& track, LyricsCallback callback);

    // formatKey: "audio:<mp3|m4a|opus|flac>" or "video:<1080|720|480|best>" (see DownloadFormats.hpp).
    // Embeds thumbnail and metadata, and uses aria2c for multi-connection downloads when installed.
    quint64 downloadTrack(const Track& track, const QString& formatKey, const QString& outputDir,
                          DownloadProgressCallback progress, DownloadCallback done);

    void cancel(quint64 id);

    // Absolute path of the yt-dlp that will be used (local audcalc bin, next to the app, PATH, or the setting).
    static QString resolveExecutable();
    static QString audioFormatFor(const QString& quality);
    static QString videoFormatFor(const QString& quality);
    static Track trackFromJson(const QJsonObject& obj, Source hint);

private:
    struct RunResult {
        bool                 started = false;
        int                  exitCode = -1;
        QProcess::ExitStatus status = QProcess::NormalExit;
        QByteArray           out;
        QByteArray           err;
    };
    using RunCallback = std::function<void(const RunResult& result)>;

    quint64 run(const QStringList& args, RunCallback done);
    QString executable() const;
    static QString errorText(const RunResult& result);

    QHash<quint64, QPointer<QProcess>> m_jobs;
    quint64 m_nextId = 1;
};

} // namespace audcalc
