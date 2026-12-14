#include "core/DownloadManager.hpp"

#include <QDir>
#include <QNetworkRequest>
#include <QTimer>
#include <QFileInfo>
#include <QStandardPaths>
#include <QStorageInfo>
#include <QFile>
#include <QRegularExpression>

#include <algorithm>
#include <utility>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include "providers/ContentFilter.hpp"

namespace audcalc {

namespace {
constexpr int kMaxConcurrent = 2;
}

DownloadManager::DownloadManager(SearchAggregator* aggregator, QObject* parent)
    : QObject(parent)
    , m_aggregator(aggregator)
    , m_nam(new QNetworkAccessManager(this))
{
}

QString DownloadManager::downloadRoot() const
{
    return ConfigManager::instance().downloadDir();
}

QString DownloadManager::sanitizeFolderName(const QString& name)
{
    static const QRegularExpression bad(QStringLiteral("[\\\\/:*?\"<>|\\x00-\\x1f]"));
    QString out = name;
    out.replace(bad, QStringLiteral("_"));
    out = out.simplified();
    while (out.endsWith(QLatin1Char('.'))) {
        out.chop(1);
    }
    if (out.size() > 80) {
        out.truncate(80);
    }
    return out.isEmpty() ? QStringLiteral("Playlist") : out;
}

QString DownloadManager::outputDirFor(const Item& item) const
{
    if (item.subfolder.isEmpty()) {
        return downloadRoot();
    }
    return downloadRoot() + QLatin1Char('/') + sanitizeFolderName(item.subfolder);
}

const DownloadManager::Item* DownloadManager::item(int id) const
{
    for (const Item& it : m_items) {
        if (it.id == id) {
            return &it;
        }
    }
    return nullptr;
}

const DownloadManager::Group* DownloadManager::group(int id) const
{
    for (const Group& g : m_groups) {
        if (g.id == id) {
            return &g;
        }
    }
    return nullptr;
}

DownloadManager::Item* DownloadManager::findMutable(int id)
{
    for (Item& it : m_items) {
        if (it.id == id) {
            return &it;
        }
    }
    return nullptr;
}

int DownloadManager::enqueue(const Track& track, const QString& format, const QString& subfolder, int groupId)
{
    if (!track.isValid()) {
        return 0;
    }
    if (filter::isMusicTrack(track)) {
        emit blockedMessage(filter::blockedMessage());
        return 0;
    }
    Item it;
    it.id = m_nextId++;
    it.groupId = groupId;
    it.track = track;
    it.format = format;
    it.subfolder = subfolder;
    m_items.append(it);
    emit itemAdded(it.id);
    pump();
    return it.id;
}

int DownloadManager::enqueuePlaylist(const QString& title, const QList<Track>& tracks, const QString& format,
                                     const QString& subfolder)
{
    Group g;
    g.id = m_nextGroupId++;
    g.title = title;
    g.format = format;
    m_groups.append(g);
    emit groupAdded(g.id);

    const QString folder = subfolder.trimmed().isEmpty() ? QString() : sanitizeFolderName(subfolder);
    for (const Track& t : tracks) {
        enqueue(t, format, folder, g.id);
    }
    return g.id;
}

void DownloadManager::pump()
{
    int running = 0;
    for (const Item& it : std::as_const(m_items)) {
        if (it.state == State::Running) {
            ++running;
        }
    }
    for (int i = 0; i < m_items.size() && running < kMaxConcurrent; ++i) {
        if (m_items.at(i).state == State::Queued) {
            startItem(m_items.at(i).id);
            ++running;
        }
    }
}

void DownloadManager::startItem(int id)
{
    Item* it = findMutable(id);
    if (!it) {
        return;
    }
    it->state = State::Running;
    it->percent = 0;
    it->error.clear();
    emit itemChanged(id);

    const Track track = it->track;
    if (track.source == Source::Spotify) {
        // Spotify has no downloadable audio: find the matching YouTube/SoundCloud track first.
        m_aggregator->resolveFallback(track, false, QSet<QString>(),
            [this, id](const StreamInfo& info, const Track& via, const QString& error) {
                const Item* cur = item(id);
                if (!cur || cur->state != State::Running) {
                    return;   // cancelled while matching
                }
                if (!error.isEmpty() || !info.isValid()) {
                    complete(id, QString(), error.isEmpty() ? QStringLiteral("No matching source was found.") : error);
                    return;
                }
                launch(id, via);
            });
        return;
    }
    launch(id, track);
}

void DownloadManager::launch(int id, const Track& source)
{
    const Item* it = item(id);
    if (!it) {
        return;
    }
    const QString format = it->format;
    QString dir = outputDirFor(*it);
    if (!QDir().mkpath(dir) || !QFileInfo(dir).isWritable()) {
        const QString fallback = QStandardPaths::writableLocation(QStandardPaths::DownloadLocation);
        if (!fallback.isEmpty() && QDir().mkpath(fallback) && QFileInfo(fallback).isWritable()) {
            dir = fallback;
        } else {
            complete(id, QString(), QStringLiteral("Download folder is not writable."));
            return;
        }
    }
    const QStorageInfo storage(dir);
    if (storage.isValid() && storage.bytesAvailable() >= 0 && storage.bytesAvailable() < 50LL * 1024 * 1024) {
        complete(id, QString(), QStringLiteral("Critically low disk space (< 50 MB) in download folder."));
        return;
    }

    if (source.source == Source::ArchiveOrg || source.source == Source::MP3Quran
        || source.source == Source::QuranicAudio || source.source == Source::Islamway
        || source.source == Source::CustomRepo) {
        launchDirectHttp(id, source, dir, 0);
        return;
    }
    const quint64 requestId = m_aggregator->ytDlp()->downloadTrack(source, format, dir,
        [this, id](const YtDlpEngine::DownloadProgress& p) {
            Item* cur = findMutable(id);
            if (!cur || cur->state != State::Running) {
                return;
            }
            if (p.percent >= 0) {
                cur->percent = p.percent;
                cur->status.clear();
            }
            if (p.speedBps >= 0.0) {
                cur->speedBps = p.speedBps;
            }
            if (p.etaSec >= 0) {
                cur->etaSec = p.etaSec;
            }
            if (p.status != QLatin1String("download") && !p.status.isEmpty()) {
                cur->status = p.status;
            }
            if (!p.destination.isEmpty() && !cur->partialFiles.contains(p.destination)) {
                cur->partialFiles.append(p.destination);
            }
            emit itemChanged(id);
        },
        [this, id](const QString& path, const QString& error) { complete(id, path, error); });

    if (Item* cur = findMutable(id)) {
        cur->requestId = requestId;
    }
}


void DownloadManager::launchDirectHttp(int id, const Track& source, const QString& dir, int attempt)
{
    m_aggregator->resolve(source, false, [this, id, source, dir, attempt](const StreamInfo& info, const Track&, const QString& err) {
        Item* cur = findMutable(id);
        if (!cur || cur->state != State::Running) return;
        if (!err.isEmpty() || info.audioUrl.isEmpty()) {
            complete(id, QString(), err.isEmpty() ? QStringLiteral("Could not resolve direct audio URL.") : err);
            return;
        }
        const QUrl url(info.audioUrl);
        QString ext = QFileInfo(url.path()).suffix().toLower();
        if (ext.isEmpty()) ext = QStringLiteral("mp3");
        const QString safeName = sanitizeFolderName(source.artist.isEmpty() ? source.title : (source.artist + QStringLiteral(" - ") + source.title));
        const QString outPath = dir + QLatin1Char('/') + safeName + QLatin1Char('.') + ext;
        const QString partPath = outPath + QStringLiteral(".part");
        if (!cur->partialFiles.contains(outPath)) cur->partialFiles.append(outPath);

        qint64 existingBytes = 0;
        if (QFile::exists(partPath)) {
            existingBytes = QFileInfo(partPath).size();
        }

        QNetworkRequest req(url);
        req.setHeader(QNetworkRequest::UserAgentHeader,
                      QStringLiteral("Mozilla/5.0 (compatible; audcalc/4.0; +https://github.com/arcalc/audcalc)"));
        if (source.source == Source::ArchiveOrg) {
            req.setRawHeader("Referer", "https://archive.org/");
        }
        if (existingBytes > 0) {
            req.setRawHeader("Range", QByteArray("bytes=") + QByteArray::number(existingBytes) + "-");
        }
        req.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);

        QNetworkReply* reply = m_nam->get(req);
        m_httpReplies.insert(id, reply);

        auto filePtr = std::make_shared<QFile>(partPath);
        const QIODevice::OpenMode mode = existingBytes > 0 ? (QIODevice::WriteOnly | QIODevice::Append) : QIODevice::WriteOnly;
        if (!filePtr->open(mode)) {
            reply->abort();
            reply->deleteLater();
            m_httpReplies.remove(id);
            complete(id, QString(), QStringLiteral("Cannot open file for writing: ") + partPath);
            return;
        }

        connect(reply, &QNetworkReply::readyRead, this, [filePtr, reply]() {
            if (filePtr->isOpen()) filePtr->write(reply->readAll());
        });

        connect(reply, &QNetworkReply::downloadProgress, this, [this, id, existingBytes](qint64 received, qint64 total) {
            Item* itemPtr = findMutable(id);
            if (!itemPtr || itemPtr->state != State::Running) return;
            if (total > 0) {
                const qint64 fullTotal = existingBytes + total;
                const qint64 fullDone = existingBytes + received;
                itemPtr->percent = static_cast<int>(std::clamp<qint64>((fullDone * 100) / fullTotal, 0, 99));
                emit itemChanged(id);
            }
        });

        connect(reply, &QNetworkReply::finished, this, [this, id, source, dir, attempt, reply, filePtr, outPath, partPath]() {
            m_httpReplies.remove(id);
            if (filePtr->isOpen()) {
                filePtr->write(reply->readAll());
                filePtr->flush();
                filePtr->close();
            }
            const auto netErr = reply->error();
            const QString errStr = reply->errorString();
            reply->deleteLater();

            Item* itemPtr = findMutable(id);
            if (!itemPtr || itemPtr->state == State::Cancelled) return;
            if (netErr == QNetworkReply::OperationCanceledError) return;

            if (netErr != QNetworkReply::NoError) {
                if (attempt < 3) {
                    const int delayMs = 1500 * (1 << attempt);
                    itemPtr->status = QStringLiteral("Retrying (%1/3)...").arg(attempt + 1);
                    emit itemChanged(id);
                    QTimer::singleShot(delayMs, this, [this, id, source, dir, attempt]() {
                        Item* curItem = findMutable(id);
                        if (curItem && curItem->state == State::Running) {
                            launchDirectHttp(id, source, dir, attempt + 1);
                        }
                    });
                    return;
                }
                complete(id, QString(), errStr);
                return;
            }
            QFile::remove(outPath);
            if (!QFile::rename(partPath, outPath)) {
                complete(id, QString(), QStringLiteral("Failed to finalize downloaded file."));
                return;
            }
            complete(id, outPath, QString());
        });
    });
}

void DownloadManager::complete(int id, const QString& path, const QString& error)
{
    Item* it = findMutable(id);
    if (!it) {
        return;
    }
    it->requestId = 0;
    if (it->state == State::Cancelled) {
        pump();
        return;
    }
    if (error.isEmpty()) {
        it->state = State::Done;
        it->percent = 100;
        it->filePath = path;
        it->speedBps = -1.0;
        it->etaSec = -1;
        it->status.clear();
        it->partialFiles.clear();   // the finished file is kept
        DatabaseManager::instance().recordDownload(it->track.uid(), path);
    } else {
        it->state = State::Failed;
        QString message = error;
        if (error.contains(QLatin1String("ffmpeg"), Qt::CaseInsensitive)
            || error.contains(QLatin1String("ffprobe"), Qt::CaseInsensitive)) {
            message += QStringLiteral(" (ffmpeg is required for this format; install it and make sure it is on PATH)");
        }
        it->error = message;
    }
    const bool ok = it->state == State::Done;
    emit itemChanged(id);
    emit finished(id, ok);
    pump();
}

void DownloadManager::cancel(int id)
{
    Item* it = findMutable(id);
    if (!it || (it->state != State::Queued && it->state != State::Running)) {
        return;
    }
    if (it->state == State::Running) {
        if (m_httpReplies.contains(id) && m_httpReplies.value(id)) {
            m_httpReplies.value(id)->abort();
            m_httpReplies.remove(id);
        }
        if (it->requestId != 0) {
            m_aggregator->ytDlp()->cancel(it->requestId);
        }
    }
    it->requestId = 0;
    it->state = State::Cancelled;
    it->speedBps = -1.0;
    it->etaSec = -1;
    // Cancelling removes the half-written files straight away.
    removePartialFiles(it->partialFiles);
    it->partialFiles.clear();
    emit itemChanged(id);
    pump();
}

int DownloadManager::removePartialFiles(const QStringList& paths)
{
    int removed = 0;
    for (const QString& path : paths) {
        for (const QString& suffix : {QString(), QStringLiteral(".part"), QStringLiteral(".ytdl"),
                                      QStringLiteral(".aria2"), QStringLiteral(".temp")}) {
            const QString file = path + suffix;
            if (QFile::exists(file) && QFile::remove(file)) {
                ++removed;
            }
        }
    }
    return removed;
}

int DownloadManager::deleteIncomplete(int id)
{
    Item* it = findMutable(id);
    if (!it || (it->state != State::Failed && it->state != State::Cancelled)) {
        return 0;
    }
    const int removed = removePartialFiles(it->partialFiles);
    it->partialFiles.clear();
    emit itemChanged(id);
    return removed;
}

void DownloadManager::cancelGroup(int groupId)
{
    QList<int> ids;
    for (const Item& it : std::as_const(m_items)) {
        if (it.groupId == groupId) {
            ids.append(it.id);
        }
    }
    for (const int id : std::as_const(ids)) {
        cancel(id);
    }
}

void DownloadManager::retry(int id)
{
    Item* it = findMutable(id);
    if (!it || (it->state != State::Failed && it->state != State::Cancelled)) {
        return;
    }
    it->state = State::Queued;
    it->percent = 0;
    it->speedBps = -1.0;
    it->etaSec = -1;
    it->error.clear();
    it->status.clear();
    emit itemChanged(id);
    pump();
}

void DownloadManager::clearFinished()
{
    QList<Item> kept;
    for (const Item& it : std::as_const(m_items)) {
        if (it.state == State::Queued || it.state == State::Running) {
            kept.append(it);
        }
    }
    m_items = kept;

    QList<Group> keptGroups;
    for (const Group& g : std::as_const(m_groups)) {
        const bool used = std::any_of(m_items.cbegin(), m_items.cend(),
                                      [&g](const Item& it) { return it.groupId == g.id; });
        if (used) {
            keptGroups.append(g);
        }
    }
    m_groups = keptGroups;
    emit cleared();
}

} // namespace audcalc
