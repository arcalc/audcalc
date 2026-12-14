#include "providers/SearchAggregator.hpp"

#include <utility>

#include <algorithm>

#include <QFileInfo>
#include <QTimer>

#include "core/Translator.hpp"
#include "providers/ContentFilter.hpp"
#include "providers/SoundCloudProvider.hpp"
#include "providers/SpotifyProvider.hpp"
#include "providers/TrackMatcher.hpp"
#include "providers/YouTubeMusicProvider.hpp"
#include "providers/ArchiveOrgProvider.hpp"
#include "providers/YouTubeProvider.hpp"

namespace audcalc {

namespace {
constexpr double kFallbackAcceptScore = 0.45;
}

struct SearchAggregator::FallbackJob {
    Track           failed;
    bool            wantVideo = false;
    QSet<QString>   excluded;
    ResolveCallback callback;
    QList<Source>   order;
    int             index = 0;
};

SearchAggregator::SearchAggregator(QObject* parent)
    : QObject(parent)
    , m_ytdlp(new YtDlpEngine(this))
    , m_youtube(new YouTubeProvider(m_ytdlp, this))
    , m_music(new YouTubeMusicProvider(m_ytdlp, this))
    , m_soundcloud(new SoundCloudProvider(m_ytdlp, this))
    , m_spotify(new SpotifyProvider(m_ytdlp, this))
    , m_archiveOrg(new ArchiveOrgProvider(this))
{
}

SpotifyProvider* SearchAggregator::spotify() const
{
    return qobject_cast<SpotifyProvider*>(m_spotify);
}

IProvider* SearchAggregator::provider(Source source) const
{
    switch (source) {
    case Source::YouTube:    return m_youtube;
    case Source::YouTubeMusic: return m_music;
    case Source::SoundCloud: return m_soundcloud;
    case Source::Spotify:    return m_spotify;
    case Source::ArchiveOrg: return m_archiveOrg;
    case Source::MP3Quran:
    case Source::QuranicAudio:
    case Source::Islamway:
    case Source::CustomRepo:
    case Source::Local:      return m_youtube;   // generic links are handled by yt-dlp
    }
    return nullptr;
}

quint64 SearchAggregator::search(const QString& query, const QList<Source>& sources, int limitPerSource)
{
    const quint64 id = m_nextSearchId++;
    SearchState state;
    QList<Source> active;

    for (const Source s : sources) {
        IProvider* p = provider(s);
        if (!p || s == Source::Local || active.contains(s)) {
            continue;
        }
        if (!p->isAvailable()) {
            state.errors.append(i18n("%1 is not configured (see Settings).").arg(p->displayName()));
            continue;
        }
        active.append(s);
    }
    state.pending = static_cast<int>(active.size());
    m_searches.insert(id, state);

    if (active.isEmpty()) {
        QTimer::singleShot(0, this, [this, id]() { finishSearch(id); });
        return id;
    }

    for (const Source s : std::as_const(active)) {
        const quint64 requestId = provider(s)->search(query, limitPerSource,
            [this, id, s](const QList<Track>& tracks, const QString& error) {
                onProviderResult(id, s, tracks, error);
            });
        const auto it = m_searches.find(id);
        if (it != m_searches.end()) {
            it.value().requestIds.insert(static_cast<int>(s), requestId);
        }
    }
    return id;
}

void SearchAggregator::cancelSearch(quint64 id)
{
    const auto it = m_searches.find(id);
    if (it == m_searches.end()) {
        return;
    }
    const SearchState state = it.value();
    m_searches.erase(it);
    for (auto r = state.requestIds.cbegin(); r != state.requestIds.cend(); ++r) {
        IProvider* p = provider(static_cast<Source>(r.key()));
        if (p) {
            p->cancel(r.value());
        }
    }
}

void SearchAggregator::onProviderResult(quint64 id, Source source, const QList<Track>& tracks,
                                        const QString& error)
{
    const auto it = m_searches.find(id);
    if (it == m_searches.end()) {
        return;   // cancelled
    }
    SearchState& state = it.value();
    state.bySource.insert(static_cast<int>(source), filter::apply(tracks));   // smart content filter
    if (!error.isEmpty()) {
        state.errors.append(error);
    }
    --state.pending;

    if (state.pending <= 0) {
        finishSearch(id);
        return;
    }
    emit partialResults(id, merge(state));
}

void SearchAggregator::finishSearch(quint64 id)
{
    const auto it = m_searches.find(id);
    if (it == m_searches.end()) {
        return;
    }
    const SearchState state = it.value();
    m_searches.erase(it);
    emit searchFinished(id, merge(state), state.errors);
}

QList<Track> SearchAggregator::merge(const SearchState& state) const
{
    // Interleave sources rank by rank so no service floods the list.
    static const Source order[] = {Source::YouTubeMusic, Source::YouTube, Source::ArchiveOrg, Source::SoundCloud, Source::Spotify};
    QList<Track> lists[5];
    qsizetype longest = 0;
    for (int i = 0; i < 5; ++i) {
        lists[i] = state.bySource.value(static_cast<int>(order[i]));
        longest = std::max<qsizetype>(longest, lists[i].size());
    }

    QList<Track> out;
    QSet<QString> seen;
    for (qsizetype rank = 0; rank < longest; ++rank) {
        for (int i = 0; i < 5; ++i) {
            if (rank >= lists[i].size()) {
                continue;
            }
            const Track& t = lists[i].at(rank);
            QString key = matcher::dedupeKey(t);
            if (key.startsWith(QLatin1Char('|'))) {
                key = t.uid();   // nothing comparable in the title
            }
            if (seen.contains(key)) {
                continue;
            }
            seen.insert(key);
            out.append(t);
        }
    }
    return out;
}

void SearchAggregator::resolve(const Track& track, bool wantVideo, ResolveCallback callback)
{
    if (track.source == Source::Local && track.webUrl.isLocalFile()) {
        const QString localPath = track.webUrl.toLocalFile();
        const QString ext = QFileInfo(localPath).suffix().toLower();
        static const QStringList kVideoExts = {
            QStringLiteral("mp4"), QStringLiteral("mkv"), QStringLiteral("webm"),
            QStringLiteral("avi"), QStringLiteral("mov"), QStringLiteral("m4v"),
            QStringLiteral("ts"),  QStringLiteral("flv"), QStringLiteral("ogv")
        };
        const bool isVideo = track.hasVideo || kVideoExts.contains(ext);
        StreamInfo info;
        info.audioUrl = localPath;
        if (isVideo) {
            info.videoUrl = localPath;
        }
        info.durationMs = track.durationMs;
        Track resolvedTrack = track;
        resolvedTrack.hasVideo = isVideo;
        QTimer::singleShot(0, this, [callback, info, resolvedTrack]() {
            callback(info, resolvedTrack, QString());
        });
        return;
    }
    if ((track.source == Source::MP3Quran || track.source == Source::QuranicAudio
         || track.source == Source::Islamway || track.source == Source::CustomRepo)
        && track.webUrl.isValid() && !track.webUrl.isLocalFile()) {
        const QString urlStr = track.webUrl.toString();
        if (urlStr.endsWith(QLatin1String(".mp3"), Qt::CaseInsensitive)
            || urlStr.endsWith(QLatin1String(".m4a"), Qt::CaseInsensitive)
            || urlStr.endsWith(QLatin1String(".opus"), Qt::CaseInsensitive)
            || urlStr.endsWith(QLatin1String(".flac"), Qt::CaseInsensitive)
            || urlStr.endsWith(QLatin1String(".ogg"), Qt::CaseInsensitive)) {
            StreamInfo info;
            info.audioUrl = urlStr;
            info.durationMs = track.durationMs;
            info.httpHeaders = {QStringLiteral("User-Agent: Mozilla/5.0 (compatible; audcalc/4.0; +https://github.com/arcalc/audcalc)")};
            QTimer::singleShot(0, this, [callback, info, track]() {
                callback(info, track, QString());
            });
            return;
        }
    }
    IProvider* p = provider(track.source);
    if (!p) {
        QTimer::singleShot(0, this, [callback, track]() {
            callback(StreamInfo(), track, QStringLiteral("No provider for this track."));
        });
        return;
    }
    p->resolvePlayable(track, wantVideo, std::move(callback));
}

void SearchAggregator::resolveFallback(const Track& failed, bool wantVideo, const QSet<QString>& excludedUids,
                                       ResolveCallback callback)
{
    auto job = std::make_shared<FallbackJob>();
    job->failed = failed;
    job->wantVideo = wantVideo;
    job->excluded = excludedUids;
    job->excluded.insert(failed.uid());
    job->callback = std::move(callback);

    const QList<Source> candidates = {Source::YouTubeMusic, Source::YouTube, Source::SoundCloud};
    for (const Source s : candidates) {
        if (s != failed.source) {
            job->order.append(s);   // other services first
        }
    }
    for (const Source s : candidates) {
        if (s == failed.source) {
            job->order.append(s);
        }
    }
    runFallbackStep(job);
}

void SearchAggregator::runFallbackStep(const std::shared_ptr<FallbackJob>& job)
{
    if (job->index >= job->order.size()) {
        job->callback(StreamInfo(), job->failed,
                      QStringLiteral("No alternative source could play this track."));
        return;
    }
    IProvider* p = provider(job->order.at(job->index));
    ++job->index;

    p->search(matcher::searchQuery(job->failed), 6,
        [this, job, p](const QList<Track>& found, const QString& error) {
            Q_UNUSED(error)
            Track best;
            double bestScore = 0.0;
            for (const Track& candidate : found) {
                if (job->excluded.contains(candidate.uid())) {
                    continue;
                }
                const double s = matcher::score(job->failed, candidate);
                if (s > bestScore) {
                    bestScore = s;
                    best = candidate;
                }
            }
            if (!best.isValid() || bestScore < kFallbackAcceptScore) {
                runFallbackStep(job);
                return;
            }
            p->resolvePlayable(best, job->wantVideo && best.hasVideo,
                [this, job, best](const StreamInfo& info, const Track& resolved, const QString& resolveError) {
                    if (!resolveError.isEmpty() || !info.isValid()) {
                        job->excluded.insert(best.uid());
                        runFallbackStep(job);
                        return;
                    }
                    job->callback(info, resolved, QString());
                });
        });
}

} // namespace audcalc
