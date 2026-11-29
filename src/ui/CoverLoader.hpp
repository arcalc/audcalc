#pragma once

#include <QHash>
#include <QNetworkAccessManager>
#include <QObject>
#include <QPixmap>
#include <QSet>
#include <QUrl>

namespace audcalc {

// Downloads and caches cover art. Request an image, then listen for loaded().
class CoverLoader : public QObject {
    Q_OBJECT

public:
    static CoverLoader& instance();

    // Returns the cached image, or a null pixmap if it is not (yet) available.
    QPixmap pixmap(const QUrl& url) const;
    void request(const QUrl& url);

signals:
    void loaded(const QUrl& url);

private:
    explicit CoverLoader(QObject* parent = nullptr);
    ~CoverLoader() override = default;

    QNetworkAccessManager m_nam;
    QHash<QUrl, QPixmap>  m_cache;
    QSet<QUrl>            m_pending;
};

} // namespace audcalc
