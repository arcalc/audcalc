#pragma once

#include <QList>
#include <QWidget>

#include "core/Track.hpp"

class QLabel;
class QListWidget;
class QPushButton;

namespace audcalc {

class QuranAudioProvider;
class SuggestionsManager;

// Nyx-inspired v4.0 Home dashboard:
//   - Hero stat cards (TRACKS, FOLDERS, RECITERS)
//   - History & Most Played (with exact play counts)
//   - Mandatory Repository-Driven Randomized Quran & Lectures Suggestions + Shuffle
class HomeView : public QWidget {
    Q_OBJECT

public:
    explicit HomeView(SuggestionsManager* suggestions, QuranAudioProvider* quran, QWidget* parent = nullptr);

    void refresh();

signals:
    void playTrackRequested(const audcalc::Track& track, const QList<audcalc::Track>& context, int index);
    void downloadRequested(const audcalc::Track& track, const QString& formatKey);
    void navigateToHistory();
    void navigateToQuran();
    void navigateToSearch();

private:
    void buildUi();
    void populateStats();
    void populateLists();

    SuggestionsManager* m_suggestions = nullptr;
    QuranAudioProvider* m_quran = nullptr;

    QLabel*      m_tracksCountLabel = nullptr;
    QLabel*      m_foldersCountLabel = nullptr;
    QLabel*      m_recitersCountLabel = nullptr;

    QListWidget* m_historyList = nullptr;
    QListWidget* m_mostPlayedList = nullptr;
    QListWidget* m_quranList = nullptr;
    QListWidget* m_lecturesList = nullptr;

    QPushButton* m_shuffleBtn = nullptr;
    QPushButton* m_historyMoreBtn = nullptr;

    QList<Track> m_historyTracks;
    QList<Track> m_mostPlayedTracks;
    QList<Track> m_quranTracks;
    QList<Track> m_lecturesTracks;
};

} // namespace audcalc
