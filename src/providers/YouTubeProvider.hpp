#pragma once

#include <QHash>
#include <QPointer>

#include "providers/IProvider.hpp"

class QNetworkAccessManager;
class QNetworkReply;

namespace audcalc {

class YouTubeProvider : public IProvider {
    Q_OBJECT

public:
    explicit YouTubeProvider(YtDlpEngine* engine, QObject* parent = nullptr);

    Source source() const override { return Source::YouTube; }
    quint64 search(const QString& query, int limit, SearchCallback callback) override;
    quint64 resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback) override;
    void cancel(quint64 requestId) override;

private:
    QPointer<YtDlpEngine>                m_engine;
    QNetworkAccessManager*               m_nam = nullptr;
    QHash<quint64, QPointer<QNetworkReply>> m_replies;
    QHash<quint64, quint64>              m_ytdlpJobs;
    quint64                              m_nextId = 1;
};

} // namespace audcalc
