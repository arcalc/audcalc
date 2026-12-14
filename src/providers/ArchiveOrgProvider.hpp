#pragma once

#include <QHash>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QPointer>

#include "providers/IProvider.hpp"

namespace audcalc {

// Searches and streams audio directly from Internet Archive (https://archive.org/).
// Supports lossless (FLAC) and lossy (OPUS, M4A, MP3, OGG) streams without yt-dlp.
class ArchiveOrgProvider : public IProvider {
    Q_OBJECT

public:
    explicit ArchiveOrgProvider(QObject* parent = nullptr);

    Source source() const override { return Source::ArchiveOrg; }
    quint64 search(const QString& query, int limit, SearchCallback callback) override;
    quint64 resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback) override;
    void cancel(quint64 requestId) override;

    // Pure parsing helpers (also used by unit tests)
    static QList<Track> parseSearchJson(const QByteArray& json);
    static QUrl pickBestAudioUrl(const QByteArray& metadataJson, const QString& identifier,
                                 const QString& preferredFormat = QStringLiteral("any"),
                                 qint64* outDurationMs = nullptr);

private:
    QNetworkAccessManager* m_nam = nullptr;
    QHash<quint64, QPointer<QNetworkReply>> m_pending;
    quint64 m_nextId = 1;
};

} // namespace audcalc
