#pragma once

#include <QList>
#include <QNetworkAccessManager>
#include <QObject>
#include <QString>

#include "core/Track.hpp"

namespace audcalc {

struct QuranReciter {
    QString id;
    QString nameEn;
    QString nameAr;
    QString riwaya;     // "Hafs", "Warsh", "Qalun", "Shu'bah", "Al-Duri"
    QString serverUrl;
    QList<int> availableSurahs;
    Source  source = Source::MP3Quran;
};

struct SurahMeta {
    int     number = 1;
    QString nameEn;
    QString nameAr;
};

// 100% Audio-Only Holy Quran provider (no written Mushaf reader).
// Loads reciters from MP3Quran API v3 and Quranicaudio.com with offline curated fallback,
// supports searching any Sheikh/Reciter across Hafs, Warsh, Qalun, Shu'bah, and Al-Duri,
// and generates continuous 114-Surah playback/download lists.
class QuranAudioProvider : public QObject {
    Q_OBJECT

public:
    explicit QuranAudioProvider(QObject* parent = nullptr);

    void fetchReciters();
    const QList<QuranReciter>& reciters() const { return m_reciters; }

    QList<QuranReciter> searchReciters(const QString& query, const QString& riwayaFilter = QString()) const;
    static QList<Track> surahTracksForReciter(const QuranReciter& reciter);
    static const QList<SurahMeta>& allSurahs();

    static QList<QuranReciter> parseMp3QuranJson(const QByteArray& json, bool arabic = false);
    static QList<QuranReciter> builtInReciters();

signals:
    void recitersUpdated();
    void fetchFailed(const QString& error);

private:
    QNetworkAccessManager* m_nam = nullptr;
    QList<QuranReciter> m_reciters;
    bool m_fetching = false;
};

} // namespace audcalc
