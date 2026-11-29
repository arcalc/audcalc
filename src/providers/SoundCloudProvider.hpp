#pragma once

#include <QPointer>

#include "providers/IProvider.hpp"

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
    QPointer<YtDlpEngine> m_engine;
};

} // namespace audcalc
