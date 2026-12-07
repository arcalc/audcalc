#pragma once

#include <QHash>
#include <QPointer>
#include <QString>

#include "providers/IProvider.hpp"

class QNetworkAccessManager;
class QNetworkReply;

namespace audcalc {

class SoundCloudProvider : public IProvider {
    Q_OBJECT

public:
    explicit SoundCloudProvider(YtDlpEngine* engine, QObject* parent = nullptr);

    Source source() const override { return Source::SoundCloud; }
    quint64 search(const QString& query, int limit, SearchCallback callback) override;
    quint64 resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback) override;
    void cancel(quint64 requestId) override;

private:
    void searchApi(quint64 reqId, const QString& query, int limit, SearchCallback callback);
    void fallbackToYtDlp(quint64 reqId, const QString& query, int limit, SearchCallback callback);

    QPointer<YtDlpEngine>                   m_engine;
    QNetworkAccessManager*                  m_nam = nullptr;
    QString                                 m_clientId;
    QHash<quint64, QPointer<QNetworkReply>> m_replies;
    QHash<quint64, quint64>                 m_ytdlpJobs;
    quint64                                 m_nextId = 1;
};

} // namespace audcalc
