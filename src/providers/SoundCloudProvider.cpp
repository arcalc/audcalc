#include "providers/SoundCloudProvider.hpp"

#include <algorithm>
#include <utility>

namespace audcalc {

SoundCloudProvider::SoundCloudProvider(YtDlpEngine* engine, QObject* parent)
    : IProvider(parent)
    , m_engine(engine)
{
}

quint64 SoundCloudProvider::search(const QString& query, int limit, SearchCallback callback)
{
    if (!m_engine) {
        QTimer::singleShot(0, this, [callback]() {
            callback(QList<Track>(), QStringLiteral("yt-dlp is not available."));
        });
        return 0;
    }
    return m_engine->search(Source::SoundCloud, query, limit, std::move(callback));
}

quint64 SoundCloudProvider::resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback)
{
    // SoundCloud has no video: always resolve the audio stream.
    Q_UNUSED(wantVideo)
    return resolveViaYtDlp(this, m_engine.data(), track, false, std::move(callback));
}

void SoundCloudProvider::cancel(quint64 requestId)
{
    if (m_engine) {
        m_engine->cancel(requestId);
    }
}

} // namespace audcalc
