#pragma once

#include <QPointer>

#include "providers/IProvider.hpp"

namespace audcalc {

// YouTube Music search (music.youtube.com) and playback through yt-dlp, no API key.
class YouTubeMusicProvider : public IProvider {
    Q_OBJECT

public:
    explicit YouTubeMusicProvider(YtDlpEngine* engine, QObject* parent = nullptr);

    Source source() const override { return Source::YouTubeMusic; }
    quint64 search(const QString& query, int limit, SearchCallback callback) override;
    quint64 resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback) override;
    void cancel(quint64 requestId) override;

private:
    QPointer<YtDlpEngine> m_engine;
};

} // namespace audcalc
