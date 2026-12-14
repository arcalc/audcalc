#pragma once

#include <QList>
#include <QNetworkAccessManager>
#include <QObject>
#include <QString>

#include "core/Track.hpp"

namespace audcalc {

struct SuggestionPlaylistRef {
    QString id;
    QString title;
    QString titleEn;
    QString url;
    Source  source = Source::YouTube;
};

struct SuggestionBundle {
    QList<SuggestionPlaylistRef> playlists;
    QList<Track>                 items;
};

// Mandatory repository-driven Quran & Lectures suggestions sync.
// Always checks raw.githubusercontent.com/arcalc/audcalc/main/suggestions/...
// with ETag (If-None-Match), caches locally, and falls back to bundled Qt resources.
class SuggestionsManager : public QObject {
    Q_OBJECT

public:
    explicit SuggestionsManager(QObject* parent = nullptr);

    void syncAll();
    void loadFromCacheOrBundle();

    QList<Track> randomizedQuranSuggestions(int count = 6) const;
    QList<Track> randomizedLecturesSuggestions(int count = 6) const;
    const SuggestionBundle& quranBundle() const { return m_quran; }
    const SuggestionBundle& lecturesBundle() const { return m_lectures; }

    static SuggestionBundle parseSuggestionsJson(const QByteArray& json);

signals:
    void suggestionsUpdated();

private:
    void syncOne(const QString& url, const QString& cacheFileName, bool isQuran);
    static QList<Track> shuffledSlice(const QList<Track>& items, int count);

    QNetworkAccessManager* m_nam = nullptr;
    SuggestionBundle m_quran;
    SuggestionBundle m_lectures;
};

} // namespace audcalc
