#pragma once

#include <QList>
#include <QWidget>

#include "core/Track.hpp"
#include "providers/QuranAudioProvider.hpp"

class QComboBox;
class QLabel;
class QLineEdit;
class QListWidget;
class QPushButton;

namespace audcalc {

// 100% Audio-Only Holy Quran view (NO written Mushaf text reader).
// Supports searching any Sheikh/Reciter across Hafs, Warsh, Qalun, Shu'bah, Al-Duri,
// continuous 114-Surah playback, and single-Surah or full-Mushaf offline downloads.
class QuranAudioView : public QWidget {
    Q_OBJECT

public:
    explicit QuranAudioView(QuranAudioProvider* provider, QWidget* parent = nullptr);

signals:
    void playFromContextRequested(const audcalc::Track& track, const QList<audcalc::Track>& context, int index);
    void downloadRequested(const audcalc::Track& track, const QString& formatKey);
    void downloadPlaylistRequested(const QString& title, const QList<audcalc::Track>& tracks);

private:
    void buildUi();
    void refreshReciterList();
    void selectReciter(int row);

    QuranAudioProvider* m_provider = nullptr;
    QLineEdit*          m_searchEdit = nullptr;
    QComboBox*          m_riwayaCombo = nullptr;
    QListWidget*        m_recitersList = nullptr;
    QLabel*             m_selectedLabel = nullptr;
    QListWidget*        m_surahsList = nullptr;
    QPushButton*        m_playAllBtn = nullptr;
    QPushButton*        m_downloadAllBtn = nullptr;

    QList<QuranReciter> m_visibleReciters;
    QList<Track>        m_currentSurahs;
    QuranReciter        m_selectedReciter;
};

} // namespace audcalc
