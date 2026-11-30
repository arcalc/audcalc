#include "providers/YouTubeProvider.hpp"

#include <algorithm>
#include <utility>

namespace audcalc {

YouTubeProvider::YouTubeProvider(YtDlpEngine* engine, QObject* parent)
    : IProvider(parent)
    , m_engine(engine)
{
}

quint64 YouTubeProvider::search(const QString& query, int limit, SearchCallback callback)
{
    if (!m_engine) {
        QTimer::singleShot(0, this, [callback]() {
            callback(QList<Track>(), QStringLiteral("yt-dlp is not available."));
        });
        return 0;
    }
    return m_engine->search(Source::YouTube, query, limit, std::move(callback));
}

quint64 YouTubeProvider::resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback)
{
    return resolveViaYtDlp(this, m_engine.data(), track, wantVideo, std::move(callback));
}

void YouTubeProvider::cancel(quint64 requestId)
{
    if (m_engine) {
        m_engine->cancel(requestId);
    }
}

} // namespace audcalc
