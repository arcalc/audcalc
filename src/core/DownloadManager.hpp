#pragma once

#include <QList>
#include <QHash>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QObject>
#include <QPointer>
#include <QString>

#include "core/Track.hpp"
#include "providers/SearchAggregator.hpp"

namespace audcalc {

// Download queue: runs a few yt-dlp downloads at a time, tracks per-item progress,
// speed and ETA, and groups the items of a playlist download.
class DownloadManager : public QObject {
    Q_OBJECT

public:
    enum class State { Queued, Running, Done, Failed, Cancelled };

    struct Item {
        int     id = 0;
        int     groupId = 0;        // 0: single download
        Track   track;
        QString format;             // see DownloadFormats.hpp
        QString subfolder;          // below the download folder (playlist title), may be empty
        State   state = State::Queued;
        int     percent = 0;
        double  speedBps = -1.0;
        qint64  etaSec = -1;
        QString status;             // post-processing text from yt-dlp
        QString filePath;
        QString error;
        QStringList partialFiles;   // files yt-dlp wrote so far (.part, intermediates, output)
        quint64 requestId = 0;
    };

    struct Group {
        int     id = 0;
        QString title;
        QString format;
    };

    explicit DownloadManager(SearchAggregator* aggregator, QObject* parent = nullptr);

    int enqueue(const Track& track, const QString& format, const QString& subfolder = QString(), int groupId = 0);
    // subfolder: name of the folder below the download folder; empty puts files directly in it.
    int enqueuePlaylist(const QString& title, const QList<Track>& tracks, const QString& format,
                        const QString& subfolder);

    void cancel(int id);
    void cancelGroup(int groupId);
    void retry(int id);
    int deleteIncomplete(int id);   // removes partial files of a cancelled/failed item; returns how many
    void clearFinished();

    const QList<Item>& items() const { return m_items; }
    const QList<Group>& groups() const { return m_groups; }
    const Item* item(int id) const;
    const Group* group(int id) const;

    QString downloadRoot() const;
    QString outputDirFor(const Item& item) const;
    static QString sanitizeFolderName(const QString& name);
    static int removePartialFiles(const QStringList& paths);

signals:
    void itemAdded(int id);
    void itemChanged(int id);
    void groupAdded(int id);
    void cleared();
    void finished(int id, bool ok);
    void blockedMessage(const QString& message);

private:
    Item* findMutable(int id);
    void pump();
    void startItem(int id);
    void launch(int id, const Track& source);
    void launchDirectHttp(int id, const Track& source, const QString& dir, int attempt = 0);
    void complete(int id, const QString& path, const QString& error);

    SearchAggregator* m_aggregator = nullptr;
    QNetworkAccessManager* m_nam = nullptr;
    QHash<int, QPointer<QNetworkReply>> m_httpReplies;
    QList<Item>  m_items;
    QList<Group> m_groups;
    int m_nextId = 1;
    int m_nextGroupId = 1;
};

} // namespace audcalc
