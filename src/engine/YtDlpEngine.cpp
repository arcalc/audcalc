#include "engine/YtDlpEngine.hpp"

#include <utility>

#include <algorithm>

#include <QCoreApplication>
#include <QDateTime>
#include <QDir>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>
#include <QStandardPaths>
#include <QTimer>
#include <QUrlQuery>

#include <memory>

#include "core/ConfigManager.hpp"

namespace audcalc {

namespace {

QString stripTopic(QString s)
{
    const QString suffix = QStringLiteral(" - Topic");
    if (s.endsWith(suffix)) {
        s.chop(suffix.size());
    }
    return s.trimmed();
}

Source sourceFromExtractor(const QString& key)
{
    const QString k = key.toLower();
    if (k.contains(QLatin1String("youtube"))) {
        return Source::YouTube;
    }
    if (k.contains(QLatin1String("soundcloud"))) {
        return Source::SoundCloud;
    }
    return Source::Local;
}

QJsonObject parseObject(const QByteArray& data)
{
    const int brace = data.indexOf('{');
    if (brace < 0) {
        return QJsonObject();
    }
    return QJsonDocument::fromJson(data.mid(brace)).object();
}

void addHeaders(QStringList& headers, const QJsonObject& format)
{
    const QJsonObject h = format.value(QStringLiteral("http_headers")).toObject();
    for (auto it = h.constBegin(); it != h.constEnd(); ++it) {
        const QString line = it.key() + QStringLiteral(": ") + it.value().toString();
        if (!headers.contains(line)) {
            headers.append(line);
        }
    }
    const QString cookies = format.value(QStringLiteral("cookies")).toString();
    if (!cookies.isEmpty()) {
        const QString line = QStringLiteral("Cookie: ") + cookies;
        if (!headers.contains(line)) {
            headers.append(line);
        }
    }
}

// Seconds since epoch at which a signed URL stops working (0 when unknown).
qint64 expiryOf(const QString& url)
{
    const QString value = QUrlQuery(QUrl(url)).queryItemValue(QStringLiteral("expire"));
    bool ok = false;
    const qint64 t = value.toLongLong(&ok);
    return ok ? t : 0;
}

StreamInfo parseStream(const QJsonObject& root)
{
    StreamInfo info;
    QList<QJsonObject> formats;
    const QJsonArray requested = root.value(QStringLiteral("requested_formats")).toArray();
    if (!requested.isEmpty()) {
        for (const QJsonValue& v : requested) {
            formats.append(v.toObject());
        }
    } else {
        formats.append(root);
    }

    const qint64 now = QDateTime::currentSecsSinceEpoch();
    qint64 expiry = now + 4 * 3600;

    for (const QJsonObject& f : std::as_const(formats)) {
        const QString url = f.value(QStringLiteral("url")).toString();
        if (url.isEmpty()) {
            continue;
        }
        if (!f.contains(QStringLiteral("vcodec"))) {
            // Unknown layout (generic extractors): let mpv decide.
            if (info.videoUrl.isEmpty()) {
                info.videoUrl = url;
            }
            if (info.audioUrl.isEmpty()) {
                info.audioUrl = url;
            }
        } else {
            const QString vcodec = f.value(QStringLiteral("vcodec")).toString();
            const bool hasVideo = !vcodec.isEmpty() && vcodec != QLatin1String("none");
            if (hasVideo) {
                if (info.videoUrl.isEmpty()) {
                    info.videoUrl = url;
                }
            } else if (info.audioUrl.isEmpty()) {
                info.audioUrl = url;
            }
        }
        addHeaders(info.httpHeaders, f);
        const qint64 e = expiryOf(url);
        if (e > now + 300) {
            expiry = std::min<qint64>(expiry, e - 120);
        }
    }

    addHeaders(info.httpHeaders, root);
    info.durationMs = qRound64(root.value(QStringLiteral("duration")).toDouble() * 1000.0);
    info.expiresAt = expiry;
    info.isLive = root.value(QStringLiteral("is_live")).toBool();
    return info;
}

struct DownloadState {
    QByteArray buffers[2];
    QString    path;
    QString    error;
};

} // namespace

YtDlpEngine::YtDlpEngine(QObject* parent)
    : QObject(parent)
{
}

YtDlpEngine::~YtDlpEngine()
{
    const auto jobs = m_jobs;
    for (auto it = jobs.cbegin(); it != jobs.cend(); ++it) {
        QProcess* p = it.value().data();
        if (!p) {
            continue;
        }
        p->disconnect(this);
        p->kill();
        p->waitForFinished(300);
    }
}

QString YtDlpEngine::resolveExecutable()
{
    QString path = ConfigManager::instance().ytDlpPath().trimmed();
    if (path.isEmpty()) {
        path = QStringLiteral("yt-dlp");
    }
    if (path == QLatin1String("yt-dlp")) {
        // 1. Prioritize native system yt-dlp (e.g. /usr/bin/yt-dlp) to avoid PyInstaller bundle issues.
        QStringList sysPaths = qEnvironmentVariable("PATH").split(QDir::listSeparator(), Qt::SkipEmptyParts);
        const QString managedBin = QDir::cleanPath(ConfigManager::binDir());
        sysPaths.erase(std::remove_if(sysPaths.begin(), sysPaths.end(), [&managedBin](const QString& p) {
            return QDir::cleanPath(p) == managedBin;
        }), sysPaths.end());
        const QString onSysPath = QStandardPaths::findExecutable(QStringLiteral("yt-dlp"), sysPaths);
        if (!onSysPath.isEmpty()) {
            return onSysPath;
        }
#ifdef Q_OS_WIN
        const QString bundled = QCoreApplication::applicationDirPath() + QStringLiteral("/yt-dlp.exe");
#else
        const QString bundled = QCoreApplication::applicationDirPath() + QStringLiteral("/yt-dlp");
#endif
        if (QFileInfo::exists(bundled)) {
            return bundled;
        }
        const QString local = QStandardPaths::findExecutable(QStringLiteral("yt-dlp"), {ConfigManager::binDir()});
        if (!local.isEmpty()) {
            return local;
        }
    }
    return path;
}

QString YtDlpEngine::executable() const
{
    return resolveExecutable();
}

QString YtDlpEngine::errorText(const RunResult& r)
{
    if (!r.started) {
        return QStringLiteral("Could not start yt-dlp. Check its path in Settings.");
    }
    const QString errStr = QString::fromUtf8(r.err);
    if (errStr.contains(QLatin1String("[PYI-")) || errStr.contains(QLatin1String("Failed to extract entry"))) {
        const QString exe = resolveExecutable();
        if (QDir::cleanPath(exe).startsWith(QDir::cleanPath(ConfigManager::binDir()))) {
            QFile::remove(exe);
        }
        return QStringLiteral("Managed yt-dlp binary was corrupted and removed. Install system yt-dlp or reinstall in Settings.");
    }
    const QStringList lines = errStr.split(QLatin1Char('\n'), Qt::SkipEmptyParts);
    for (qsizetype i = lines.size() - 1; i >= 0; --i) {
        const QString line = lines.at(i).trimmed();
        if (line.startsWith(QLatin1String("ERROR"))) {
            return line;
        }
    }
    for (qsizetype i = lines.size() - 1; i >= 0; --i) {
        const QString line = lines.at(i).trimmed();
        if (!line.startsWith(QLatin1String("File ")) && !line.startsWith(QLatin1String("Traceback"))) {
            return line;
        }
    }
    return QStringLiteral("yt-dlp exited with code %1.").arg(r.exitCode);
}

// Audio-only requests use "bestaudio": yt-dlp only falls back to a muxed format (the final
// "/best") when a site offers no audio-only stream, so no video is fetched in the normal case.
QString YtDlpEngine::audioFormatFor(const QString& quality)
{
    if (quality == QLatin1String("medium")) {
        return QStringLiteral("bestaudio[abr<=128][format_note!*=dubbed][format_note!*=Dubbed]/bestaudio[abr<=128]/bestaudio[format_note!*=dubbed][format_note!*=Dubbed]/bestaudio/best");
    }
    if (quality == QLatin1String("high")) {
        return QStringLiteral("bestaudio[abr<=160][format_note!*=dubbed][format_note!*=Dubbed]/bestaudio[abr<=160]/bestaudio[format_note!*=dubbed][format_note!*=Dubbed]/bestaudio/best");
    }
    return QStringLiteral("bestaudio[format_note!*=dubbed][format_note!*=Dubbed]/bestaudio/best");
}

QString YtDlpEngine::videoFormatFor(const QString& quality)
{
    bool ok = false;
    const int height = quality.toInt(&ok);
    if (!ok || height <= 0) {
        return QStringLiteral("bv*+ba/b");
    }
    return QStringLiteral("bv*[height<=%1]+ba/b[height<=%1]/bv*+ba/b").arg(height);
}

Track YtDlpEngine::trackFromJson(const QJsonObject& obj, Source hint)
{
    const QString id = obj.value(QStringLiteral("id")).toVariant().toString();
    if (id.isEmpty()) {
        return Track();
    }
    if ((hint == Source::YouTube || hint == Source::YouTubeMusic) && id.size() != 11) {
        return Track();   // channels and playlists share search results
    }

    QString title = obj.value(QStringLiteral("track")).toString();
    if (title.isEmpty()) {
        title = obj.value(QStringLiteral("title")).toString();
    }
    if (title.isEmpty()) {
        return Track();
    }

    const QString rawUploader = obj.value(QStringLiteral("uploader")).toString();
    const QString rawChannel = obj.value(QStringLiteral("channel")).toString();
    QString artist = obj.value(QStringLiteral("artist")).toString();
    if (artist.isEmpty()) {
        artist = rawUploader;
    }
    if (artist.isEmpty()) {
        artist = rawChannel;
    }

    Track t;
    t.source = hint;
    t.id = id;
    t.title = title.trimmed();
    t.artist = stripTopic(artist);
    t.album = obj.value(QStringLiteral("album")).toString();
    const QJsonArray cats = obj.value(QStringLiteral("categories")).toArray();
    if (!cats.isEmpty()) {
        t.category = cats.first().toString();
    }
    if (t.category.isEmpty()
        && (rawUploader.endsWith(QLatin1String(" - Topic")) || rawChannel.endsWith(QLatin1String(" - Topic"))
            || !obj.value(QStringLiteral("track")).toString().isEmpty())) {
        t.category = QStringLiteral("Music");
    }
    t.isrc = obj.value(QStringLiteral("isrc")).toString();
    t.durationMs = qRound64(obj.value(QStringLiteral("duration")).toDouble() * 1000.0);

    QString page = obj.value(QStringLiteral("webpage_url")).toString();
    if (page.isEmpty()) {
        page = obj.value(QStringLiteral("url")).toString();
    }

    switch (hint) {
    case Source::YouTube:
    case Source::YouTubeMusic:
        t.webUrl = QUrl((hint == Source::YouTubeMusic ? QStringLiteral("https://music.youtube.com/watch?v=")
                                                      : QStringLiteral("https://www.youtube.com/watch?v=")) + id);
        t.coverUrl = QUrl(QStringLiteral("https://i.ytimg.com/vi/%1/mqdefault.jpg").arg(id));
        t.hasVideo = true;
        break;
    case Source::SoundCloud: {
        t.webUrl = QUrl(page);
        QString cover = obj.value(QStringLiteral("thumbnail")).toString();
        if (cover.isEmpty()) {
            const QJsonArray thumbs = obj.value(QStringLiteral("thumbnails")).toArray();
            if (!thumbs.isEmpty()) {
                cover = thumbs.last().toObject().value(QStringLiteral("url")).toString();
            }
        }
        t.coverUrl = QUrl(cover);
        t.hasVideo = false;
        break;
    }
    case Source::Spotify:
    case Source::Local:
        t.webUrl = QUrl(page);
        t.coverUrl = QUrl(obj.value(QStringLiteral("thumbnail")).toString());
        t.hasVideo = true;
        break;
    case Source::ArchiveOrg:
    case Source::MP3Quran:
    case Source::QuranicAudio:
    case Source::Islamway:
    case Source::CustomRepo:
        t.webUrl = QUrl(page);
        t.coverUrl = QUrl(obj.value(QStringLiteral("thumbnail")).toString());
        t.hasVideo = false;
        break;
    }

    if (!t.webUrl.isValid() || t.webUrl.isEmpty()) {
        return Track();
    }
    return t;
}

quint64 YtDlpEngine::run(const QStringList& args, RunCallback done)
{
    const quint64 id = m_nextId++;
    auto* proc = new QProcess(this);
    m_jobs.insert(id, proc);

    auto finishedFlag = std::make_shared<bool>(false);
    const auto complete = [this, id, proc, finishedFlag, done](bool started, int exitCode,
                                                               QProcess::ExitStatus status) {
        if (*finishedFlag) {
            return;
        }
        *finishedFlag = true;
        RunResult r;
        r.started = started;
        r.exitCode = exitCode;
        r.status = status;
        r.out = proc->readAllStandardOutput();
        r.err = proc->readAllStandardError();
        m_jobs.remove(id);
        proc->deleteLater();
        done(r);
    };

    connect(proc, &QProcess::errorOccurred, this, [complete](QProcess::ProcessError error) {
        if (error == QProcess::FailedToStart) {
            complete(false, -1, QProcess::CrashExit);
        }
    });
    connect(proc, &QProcess::finished, this, [complete](int exitCode, QProcess::ExitStatus status) {
        complete(true, exitCode, status);
    });

    proc->setProgram(executable());
    proc->setArguments(args);
    proc->start();
    return id;
}

void YtDlpEngine::cancel(quint64 id)
{
    if (id == 0) {
        return;
    }
    QProcess* p = m_jobs.take(id).data();
    if (!p) {
        return;
    }
    p->disconnect(this);
    p->kill();
    p->waitForFinished(300);
    p->deleteLater();
}

quint64 YtDlpEngine::search(Source source, const QString& query, int limit, SearchCallback callback)
{
    QString prefix;
    if (source == Source::YouTube) {
        prefix = QStringLiteral("ytsearch");
    } else if (source == Source::SoundCloud) {
        prefix = QStringLiteral("scsearch");
    } else if (source == Source::YouTubeMusic) {
        prefix = QStringLiteral("ytmusic");   // handled below with the music.youtube.com search URL
    }
    if (prefix.isEmpty() || query.trimmed().isEmpty()) {
        QTimer::singleShot(0, this, [callback]() {
            callback(QList<Track>(), QStringLiteral("Nothing to search for."));
        });
        return 0;
    }

    const int count = std::clamp(limit, 1, 50);
    const QString target = source == Source::YouTubeMusic
        ? QStringLiteral("https://music.youtube.com/search?q=") + QString::fromLatin1(QUrl::toPercentEncoding(query.trimmed()))
        : QStringLiteral("%1%2:%3").arg(prefix).arg(count).arg(query.trimmed());
    const QStringList args = {
        QStringLiteral("--flat-playlist"),
        QStringLiteral("--dump-json"),
        QStringLiteral("--no-warnings"),
        QStringLiteral("--skip-download"),
        QStringLiteral("--ignore-errors"),
        QStringLiteral("--socket-timeout"), QStringLiteral("15"),
        QStringLiteral("--playlist-end"), QString::number(count),
        target,
    };

    return run(args, [callback, source](const RunResult& r) {
        QList<Track> tracks;
        const QList<QByteArray> lines = r.out.split('\n');
        for (const QByteArray& line : lines) {
            if (line.trimmed().isEmpty()) {
                continue;
            }
            const Track t = YtDlpEngine::trackFromJson(QJsonDocument::fromJson(line).object(), source);
            if (t.isValid()) {
                tracks.append(t);
            }
        }
        if (tracks.isEmpty() && (!r.started || r.exitCode != 0)) {
            callback(tracks, YtDlpEngine::errorText(r));
            return;
        }
        callback(tracks, QString());
    });
}

quint64 YtDlpEngine::resolveStream(const Track& track, bool wantVideo, StreamCallback callback)
{
    ConfigManager& cfg = ConfigManager::instance();
    const QString format = wantVideo ? videoFormatFor(cfg.preferredVideoQuality())
                                     : audioFormatFor(cfg.preferredAudioQuality());
    const QStringList args = {
        QStringLiteral("--dump-single-json"),
        QStringLiteral("--no-warnings"),
        QStringLiteral("--no-playlist"),
        QStringLiteral("--socket-timeout"), QStringLiteral("20"),
        QStringLiteral("--extractor-args"), QStringLiteral("youtube:player_client=ios,android_vr,web"),
        QStringLiteral("-f"), format,
        track.webUrl.toString(QUrl::FullyEncoded),
    };

    return run(args, [callback](const RunResult& r) {
        const QJsonObject root = parseObject(r.out);
        if (root.isEmpty()) {
            callback(StreamInfo(), YtDlpEngine::errorText(r));
            return;
        }
        const StreamInfo info = parseStream(root);
        if (!info.isValid()) {
            callback(StreamInfo(), QStringLiteral("yt-dlp returned no playable stream."));
            return;
        }
        callback(info, QString());
    });
}

quint64 YtDlpEngine::inspectUrl(const QUrl& url, InspectCallback callback)
{
    const QStringList args = {
        QStringLiteral("--dump-single-json"),
        QStringLiteral("--flat-playlist"),
        QStringLiteral("--no-warnings"),
        QStringLiteral("--socket-timeout"), QStringLiteral("20"),
        url.toString(QUrl::FullyEncoded),
    };

    return run(args, [callback, url](const RunResult& r) {
        InspectResult result;
        const QJsonObject root = parseObject(r.out);
        if (root.isEmpty()) {
            callback(result, YtDlpEngine::errorText(r));
            return;
        }

        result.title = root.value(QStringLiteral("title")).toString();
        const QString rootKey = root.value(QStringLiteral("extractor_key")).toString();
        const Source rootSource = sourceFromExtractor(rootKey);

        if (root.value(QStringLiteral("_type")).toString() == QLatin1String("playlist")) {
            result.isPlaylist = true;
            const QJsonArray entries = root.value(QStringLiteral("entries")).toArray();
            for (const QJsonValue& v : entries) {
                const QJsonObject e = v.toObject();
                const QString key = e.value(QStringLiteral("ie_key")).toString();
                const Source s = key.isEmpty() ? rootSource : sourceFromExtractor(key);
                const Track t = YtDlpEngine::trackFromJson(e, s);
                if (t.isValid()) {
                    result.tracks.append(t);
                }
            }
        } else {
            QJsonObject single = root;
            if (single.value(QStringLiteral("webpage_url")).toString().isEmpty()) {
                single.insert(QStringLiteral("webpage_url"), url.toString());
            }
            const Track t = YtDlpEngine::trackFromJson(single, rootSource);
            if (t.isValid()) {
                result.tracks.append(t);
            }
        }

        if (result.tracks.isEmpty()) {
            callback(result, r.exitCode != 0 ? YtDlpEngine::errorText(r)
                                             : QStringLiteral("No playable items were found at that link."));
            return;
        }
        callback(result, QString());
    });
}

quint64 YtDlpEngine::downloadTrack(const Track& track, const QString& formatKey, const QString& outputDir,
                                   DownloadProgressCallback progress, DownloadCallback done)
{
    const quint64 id = m_nextId++;
    QDir().mkpath(outputDir);

    // Accept "audio", plain heights and "best" for backward compatibility.
    QString key = formatKey;
    if (key == QLatin1String("audio")) {
        key = QStringLiteral("audio:m4a");
    } else if (!key.contains(QLatin1Char(':'))) {
        key = QStringLiteral("video:") + key;
    }
    const QString kind = key.section(QLatin1Char(':'), 0, 0);
    const QString arg = key.section(QLatin1Char(':'), 1);

    QStringList args = {
        QStringLiteral("--no-playlist"),
        QStringLiteral("--newline"),
        QStringLiteral("--no-warnings"),
        QStringLiteral("--extractor-args"), QStringLiteral("youtube:player_client=ios,android_vr,web"),
        QStringLiteral("--windows-filenames"),
        QStringLiteral("--embed-metadata"),
        QStringLiteral("--embed-thumbnail"),
        QStringLiteral("--progress"),
        QStringLiteral("--progress-template"),
        QStringLiteral("download:AUDCALC|%(progress.downloaded_bytes)s|%(progress.total_bytes)s|"
                       "%(progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s"),
        QStringLiteral("--print"), QStringLiteral("after_move:filepath"),
    };

    if (kind == QLatin1String("audio")) {
        const QString codec = arg.isEmpty() ? QStringLiteral("m4a") : arg;
        if (!QStandardPaths::findExecutable(QStringLiteral("ffmpeg")).isEmpty()) {
            args << QStringLiteral("-f") << audioFormatFor(ConfigManager::instance().preferredAudioQuality())
                 << QStringLiteral("-x") << QStringLiteral("--audio-format") << codec;
        } else {
            args << QStringLiteral("-f") << audioFormatFor(ConfigManager::instance().preferredAudioQuality());
        }
        if (codec == QLatin1String("mp3")) {
            args << QStringLiteral("--audio-quality") << QStringLiteral("320K");
        }
    } else {
        bool ok = false;
        const int height = arg.toInt(&ok);
        if (ok && height > 0) {
            args << QStringLiteral("-f")
                 << QStringLiteral("bv*[height<=%1]+ba[format_note!*=dubbed][format_note!*=Dubbed]/bv*[height<=%1]+ba/b[height<=%1]/b").arg(height)
                 << QStringLiteral("--merge-output-format") << QStringLiteral("mp4");
        } else {
            args << QStringLiteral("-f") << QStringLiteral("bv*+ba[format_note!*=dubbed][format_note!*=Dubbed]/bv*+ba/b");
        }
    }

    // Multi-connection downloads when aria2c is available.
    if (!QStandardPaths::findExecutable(QStringLiteral("aria2c")).isEmpty()) {
        args << QStringLiteral("--external-downloader") << QStringLiteral("aria2c")
             << QStringLiteral("--downloader-args") << QStringLiteral("aria2c:-x 8 -k 1M");
    }

    args << QStringLiteral("-P") << outputDir
         << QStringLiteral("-o") << QStringLiteral("%(title).150B.%(ext)s")
         << track.webUrl.toString(QUrl::FullyEncoded);

    auto* proc = new QProcess(this);
    m_jobs.insert(id, proc);
    auto state = std::make_shared<DownloadState>();

    const auto handleLine = [state, progress](const QString& raw) {
        const QString line = raw.trimmed();
        if (line.isEmpty()) {
            return;
        }
        if (line.startsWith(QLatin1String("AUDCALC|"))) {
            const QStringList f = line.split(QLatin1Char('|'));
            if (f.size() >= 6 && progress) {
                DownloadProgress p;
                const double downloaded = f.at(1).toDouble();
                const double exact = f.at(2).toDouble();
                const double total = exact > 0.0 ? exact : f.at(3).toDouble();
                if (total > 0.0) {
                    p.percent = std::clamp(qRound(downloaded / total * 100.0), 0, 100);
                }
                bool ok = false;
                const double speed = f.at(4).toDouble(&ok);
                if (ok) {
                    p.speedBps = speed;
                }
                const qint64 eta = f.at(5).toLongLong(&ok);
                if (ok) {
                    p.etaSec = eta;
                }
                p.status = QStringLiteral("download");
                progress(p);
            }
            return;
        }
        static const QRegularExpression percentRe(QStringLiteral("\\[download\\]\\s+(\\d+(?:\\.\\d+)?)%"));
        const QRegularExpressionMatch m = percentRe.match(line);
        if (m.hasMatch()) {
            if (progress) {
                DownloadProgress p;
                p.percent = std::clamp(qRound(m.captured(1).toDouble()), 0, 100);
                p.status = QStringLiteral("download");
                progress(p);
            }
            return;
        }
        if (line.startsWith(QLatin1String("ERROR"))) {
            state->error = line;
            return;
        }
        static const QRegularExpression destinationRe(QStringLiteral("^\\[[^\\]]+\\].*?(?:Destination: |Merging formats into \")(.+?)\"?$"));
        const QRegularExpressionMatch dest = destinationRe.match(line);
        if (dest.hasMatch()) {
            if (progress) {
                DownloadProgress p;
                p.destination = dest.captured(1);
                progress(p);
            }
            return;
        }
        if (line.startsWith(QLatin1Char('['))) {
            if (progress) {
                DownloadProgress p;
                p.status = line.left(80);   // post-processing: merging, extracting audio, embedding
                progress(p);
            }
            return;
        }
        if (QFileInfo::exists(line)) {
            state->path = line;
        }
    };

    const auto pump = [proc, state, handleLine](int channel) {
        const QByteArray data = channel == 0 ? proc->readAllStandardOutput() : proc->readAllStandardError();
        QByteArray& buffer = state->buffers[channel];
        buffer.append(data);
        qsizetype idx = buffer.indexOf('\n');
        while (idx >= 0) {
            handleLine(QString::fromUtf8(buffer.left(idx)));
            buffer.remove(0, idx + 1);
            idx = buffer.indexOf('\n');
        }
    };

    auto finishedFlag = std::make_shared<bool>(false);
    const auto complete = [this, id, proc, state, pump, handleLine, done, finishedFlag](
                              bool started, int exitCode, QProcess::ExitStatus status, const QString& startError) {
        if (*finishedFlag) {
            return;
        }
        *finishedFlag = true;
        pump(0);
        pump(1);
        for (int c = 0; c < 2; ++c) {
            if (!state->buffers[c].isEmpty()) {
                handleLine(QString::fromUtf8(state->buffers[c]));
                state->buffers[c].clear();
            }
        }
        m_jobs.remove(id);
        proc->deleteLater();
        if (!done) {
            return;
        }
        if (started && status == QProcess::NormalExit && exitCode == 0 && !state->path.isEmpty()) {
            done(state->path, QString());
        } else if (!startError.isEmpty()) {
            done(QString(), startError);
        } else if (!state->error.isEmpty()) {
            done(QString(), state->error);
        } else {
            done(QString(), QStringLiteral("The download did not finish."));
        }
    };

    connect(proc, &QProcess::readyReadStandardOutput, this, [pump]() { pump(0); });
    connect(proc, &QProcess::readyReadStandardError, this, [pump]() { pump(1); });
    connect(proc, &QProcess::errorOccurred, this, [complete](QProcess::ProcessError error) {
        if (error == QProcess::FailedToStart) {
            complete(false, -1, QProcess::CrashExit,
                     QStringLiteral("Could not start yt-dlp. Check its path in Settings."));
        }
    });
    connect(proc, &QProcess::finished, this, [complete](int exitCode, QProcess::ExitStatus status) {
        complete(true, exitCode, status, QString());
    });

    proc->setProgram(executable());
    proc->setArguments(args);
    proc->start();
    return id;
}


namespace {

QString cleanVttText(const QString& raw)
{
    const QStringList lines = raw.split(QLatin1Char('\n'));
    QStringList out;
    QString prev;
    QString currentStamp;
    static const QRegularExpression tagRe(QStringLiteral("<[^>]+>"));
    static const QRegularExpression tsRangeRe(QStringLiteral(R"(^(?:(\d{2}):)?(\d{2}):(\d{2})[.,](\d{2,3})\s*-->)"));
    for (QString line : lines) {
        line = line.trimmed();
        if (line.isEmpty() || line.startsWith(QLatin1String("WEBVTT"))
            || line.startsWith(QLatin1String("Kind:")) || line.startsWith(QLatin1String("Language:"))) {
            continue;
        }
        const QRegularExpressionMatch tm = tsRangeRe.match(line);
        if (tm.hasMatch()) {
            const int hh = tm.captured(1).isEmpty() ? 0 : tm.captured(1).toInt();
            const int mm = hh * 60 + tm.captured(2).toInt();
            const int ss = tm.captured(3).toInt();
            const int cs = tm.captured(4).left(2).toInt();
            currentStamp = QStringLiteral("[%1:%2.%3]")
                               .arg(mm, 2, 10, QLatin1Char('0'))
                               .arg(ss, 2, 10, QLatin1Char('0'))
                               .arg(cs, 2, 10, QLatin1Char('0'));
            continue;
        }
        bool isNum = false;
        line.toInt(&isNum);
        if (isNum) {
            continue;
        }
        line.remove(tagRe);
        line = line.trimmed();
        if (!line.isEmpty() && line != prev) {
            out.append(currentStamp.isEmpty() ? line : (currentStamp + QLatin1Char(' ') + line));
            prev = line;
        }
    }
    return out.join(QLatin1Char('\n'));
}

QString pickSubtitleUrl(const QJsonObject& root)
{
    for (const char* field : {"subtitles", "automatic_captions"}) {
        const QJsonObject langs = root.value(QLatin1String(field)).toObject();
        for (const char* lang : {"ar", "en", "en-US", "en-GB"}) {
            const QJsonArray arr = langs.value(QLatin1String(lang)).toArray();
            for (const QJsonValue& v : arr) {
                const QJsonObject item = v.toObject();
                const QString ext = item.value(QStringLiteral("ext")).toString();
                if (ext == QLatin1String("vtt") || ext == QLatin1String("srt")) {
                    const QString u = item.value(QStringLiteral("url")).toString();
                    if (!u.isEmpty()) {
                        return u;
                    }
                }
            }
        }
    }
    return QString();
}

} // namespace

quint64 YtDlpEngine::fetchLyricsOrDescription(const Track& track, LyricsCallback callback)
{
    if (!track.webUrl.isValid() || track.webUrl.isLocalFile()) {
        QTimer::singleShot(0, this, [callback]() {
            callback(QString(), QStringLiteral("No online lyrics or captions available for local files."));
        });
        return 0;
    }

    const QStringList args = {
        QStringLiteral("--dump-single-json"),
        QStringLiteral("--skip-download"),
        QStringLiteral("--write-auto-sub"),
        QStringLiteral("--sub-lang"), QStringLiteral("ar,en"),
        QStringLiteral("--no-warnings"),
        QStringLiteral("--no-playlist"),
        QStringLiteral("--socket-timeout"), QStringLiteral("15"),
        track.webUrl.toString(QUrl::FullyEncoded),
    };

    return run(args, [this, callback](const RunResult& r) {
        const QJsonObject root = parseObject(r.out);
        if (root.isEmpty()) {
            callback(QString(), YtDlpEngine::errorText(r));
            return;
        }
        const QString desc = root.value(QStringLiteral("description")).toString().trimmed();
        const QString subUrl = pickSubtitleUrl(root);
        if (subUrl.isEmpty()) {
            if (!desc.isEmpty()) {
                callback(desc, QString());
            } else {
                callback(QString(), QStringLiteral("No lyrics, captions, or description found."));
            }
            return;
        }

        auto* nam = new QNetworkAccessManager(this);
        QNetworkRequest req{QUrl(subUrl)};
        QNetworkReply* reply = nam->get(req);
        QTimer::singleShot(12000, reply, [reply]() {
            if (reply->isRunning()) {
                reply->abort();
            }
        });
        connect(reply, &QNetworkReply::finished, this, [reply, nam, desc, callback]() {
            reply->deleteLater();
            nam->deleteLater();
            if (reply->error() == QNetworkReply::NoError) {
                const QString cleaned = cleanVttText(QString::fromUtf8(reply->readAll()));
                if (!cleaned.isEmpty()) {
                    QString combined = cleaned;
                    if (!desc.isEmpty()) {
                        combined += QStringLiteral("\n\n---\n\n") + desc;
                    }
                    callback(combined, QString());
                    return;
                }
            }
            if (!desc.isEmpty()) {
                callback(desc, QString());
            } else {
                callback(QString(), QStringLiteral("Could not load captions."));
            }
        });
    });
}

} // namespace audcalc
