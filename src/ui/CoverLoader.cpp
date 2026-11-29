#include "ui/CoverLoader.hpp"

#include <QCoreApplication>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QTimer>

namespace audcalc {

namespace {
constexpr int kMaxCached = 200;
}

CoverLoader& CoverLoader::instance()
{
    static CoverLoader* inst = new CoverLoader(QCoreApplication::instance());
    return *inst;
}

CoverLoader::CoverLoader(QObject* parent)
    : QObject(parent)
{
    m_nam.setRedirectPolicy(QNetworkRequest::NoLessSafeRedirectPolicy);
}

QPixmap CoverLoader::pixmap(const QUrl& url) const
{
    return m_cache.value(url);
}

void CoverLoader::request(const QUrl& url)
{
    if (url.isEmpty() || !url.isValid() || m_cache.contains(url) || m_pending.contains(url)) {
        return;
    }
    m_pending.insert(url);

    QNetworkReply* reply = m_nam.get(QNetworkRequest(url));
    QTimer::singleShot(15000, reply, [reply]() {
        if (reply->isRunning()) {
            reply->abort();
        }
    });
    connect(reply, &QNetworkReply::finished, this, [this, reply, url]() {
        reply->deleteLater();
        m_pending.remove(url);
        QPixmap pm;
        if (reply->error() == QNetworkReply::NoError && pm.loadFromData(reply->readAll())) {
            if (m_cache.size() >= kMaxCached) {
                m_cache.clear();
            }
            m_cache.insert(url, pm);
            emit loaded(url);
        }
    });
}

} // namespace audcalc
