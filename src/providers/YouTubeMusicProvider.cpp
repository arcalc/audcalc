#include "providers/YouTubeMusicProvider.hpp"

#include <utility>

namespace audcalc {

YouTubeMusicProvider::YouTubeMusicProvider(YtDlpEngine* engine, QObject* parent)
    : IProvider(parent)
    , m_engine(engine)
{
}

quint64 YouTubeMusicProvider::search(const QString& query, int limit, SearchCallback callback)
{
    if (!m_engine) {
        QTimer::singleShot(0, this, [callback]() {
            callback(QList<Track>(), QStringLiteral("yt-dlp is not available."));
        });
        return 0;
    }
    return m_engine->search(Source::YouTubeMusic, query, limit, std::move(callback));
}

quint64 YouTubeMusicProvider::resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback)
{
    return resolveViaYtDlp(this, m_engine.data(), track, wantVideo, std::move(callback));
}

void YouTubeMusicProvider::cancel(quint64 requestId)
{
    if (m_engine) {
        m_engine->cancel(requestId);
    }
}

} // namespace audcalc
