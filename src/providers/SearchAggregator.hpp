#pragma once

#include <QHash>
#include <QList>
#include <QObject>
#include <QSet>
#include <QString>
#include <QStringList>

#include <memory>

#include "engine/YtDlpEngine.hpp"
#include "providers/IProvider.hpp"

namespace audcalc {

// Owns yt-dlp and all providers. Searches every source concurrently (async
// signals/callbacks), merges and de-duplicates results, resolves streams and
// finds an alternative source when a stream fails.
class SearchAggregator : public QObject {
    Q_OBJECT

public:
    using ResolveCallback  = IProvider::ResolveCallback;
    using ProgressCallback = YtDlpEngine::ProgressCallback;
    using DoneCallback     = YtDlpEngine::DownloadCallback;

    explicit SearchAggregator(QObject* parent = nullptr);

    YtDlpEngine* ytDlp() const { return m_ytdlp; }
    IProvider* provider(Source source) const;

    // Starts a concurrent search; results arrive through partialResults() and
    // searchFinished(). `sources` is the filter (e.g. only YouTube).
    quint64 search(const QString& query, const QList<Source>& sources, int limitPerSource = 12);
    void cancelSearch(quint64 id);

    // Resolves a playable stream through the track's own provider.
    void resolve(const Track& track, bool wantVideo, ResolveCallback callback);

    // Finds the same recording on another source and resolves it. Tracks in
    // `excludedUids` (streams that already failed) are skipped.
    void resolveFallback(const Track& failed, bool wantVideo, const QSet<QString>& excludedUids,
                         ResolveCallback callback);

    // Offline download. Spotify tracks are bridged to a playable source first.
    void download(const Track& track, const QString& quality, const QString& outputDir,
                  ProgressCallback progress, DoneCallback done);

signals:
    void partialResults(quint64 id, const QList<audcalc::Track>& merged);
    void searchFinished(quint64 id, const QList<audcalc::Track>& merged, const QStringList& errors);

private:
    struct SearchState {
        QHash<int, QList<Track>> bySource;
        QHash<int, quint64>      requestIds;
        QStringList              errors;
        int                      pending = 0;
    };
    struct FallbackJob;

    void onProviderResult(quint64 id, Source source, const QList<Track>& tracks, const QString& error);
    void finishSearch(quint64 id);
    QList<Track> merge(const SearchState& state) const;
    void runFallbackStep(const std::shared_ptr<FallbackJob>& job);

    YtDlpEngine*  m_ytdlp = nullptr;
    IProvider*    m_youtube = nullptr;
    IProvider*    m_soundcloud = nullptr;
    IProvider*    m_spotify = nullptr;

    QHash<quint64, SearchState> m_searches;
    quint64 m_nextSearchId = 1;
};

} // namespace audcalc
