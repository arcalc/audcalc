#pragma once

#include <QObject>
#include <QString>
#include <QTimer>

#include <functional>
#include <optional>

#include "core/DatabaseManager.hpp"
#include "core/StreamInfo.hpp"
#include "core/Track.hpp"
#include "engine/YtDlpEngine.hpp"

namespace audcalc {

// A music source. Requests are asynchronous: callbacks run on the GUI thread,
// never synchronously from inside the call, and never after cancel().
class IProvider : public QObject {
    Q_OBJECT

public:
    using SearchCallback  = std::function<void(const QList<Track>& tracks, const QString& error)>;
    // `resolved` is the track that is actually played (for Spotify: the YouTube
    // or SoundCloud match; for the other providers: the track itself).
    using ResolveCallback = std::function<void(const StreamInfo& info, const Track& resolved,
                                               const QString& error)>;

    explicit IProvider(QObject* parent = nullptr) : QObject(parent) {}
    ~IProvider() override = default;

    virtual Source source() const = 0;
    virtual QString displayName() const { return sourceDisplayName(source()); }
    virtual bool isAvailable() const { return true; }

    virtual quint64 search(const QString& query, int limit, SearchCallback callback) = 0;
    virtual quint64 resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback) = 0;
    virtual void cancel(quint64 requestId) = 0;

protected:
    // Cache-aware stream resolution through yt-dlp, shared by the yt-dlp backed providers.
    static quint64 resolveViaYtDlp(QObject* context, YtDlpEngine* engine, const Track& track,
                                   bool wantVideo, ResolveCallback callback)
    {
        const QString mode = wantVideo ? QStringLiteral("video") : QStringLiteral("audio");
        const std::optional<StreamInfo> cached = DatabaseManager::instance().getStream(track.uid(), mode);
        if (cached.has_value()) {
            const StreamInfo info = *cached;
            QTimer::singleShot(0, context, [callback, info, track]() { callback(info, track, QString()); });
            return 0;
        }
        if (!engine) {
            QTimer::singleShot(0, context, [callback, track]() {
                callback(StreamInfo(), track, QStringLiteral("yt-dlp is not available."));
            });
            return 0;
        }
        return engine->resolveStream(track, wantVideo,
            [callback, track, mode](const StreamInfo& info, const QString& error) {
                if (error.isEmpty() && info.isValid()) {
                    DatabaseManager::instance().putStream(track.uid(), mode, info);
                }
                callback(info, track, error);
            });
    }
};

} // namespace audcalc
