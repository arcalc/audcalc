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
    using ProgressCallback = std::function<void(int percent, const QString& status)>;
    using DownloadCallback = std::function<void(const QString& filePath, const QString& error)>;

    explicit YtDlpEngine(QObject* parent = nullptr);
    ~YtDlpEngine() override;

    // ytsearchN: (YouTube) or scsearchN: (SoundCloud) with --dump-json --flat-playlist.
    quint64 search(Source source, const QString& query, int limit, SearchCallback callback);

    // Resolves direct audio (or video) stream URLs for a track.
    quint64 resolveStream(const Track& track, bool wantVideo, StreamCallback callback);

    // Inspects a pasted link: a single track or a playlist.
    quint64 inspectUrl(const QUrl& url, InspectCallback callback);

    // quality: "audio" for audio only, otherwise a video height ("360".."1080") or "best".
    quint64 downloadTrack(const Track& track, const QString& quality, const QString& outputDir,
                          ProgressCallback progress, DownloadCallback done);

    void cancel(quint64 id);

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
