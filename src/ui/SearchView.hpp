#pragma once

#include <QList>
#include <QTimer>
#include <QWidget>

#include "core/Track.hpp"
#include "providers/SearchAggregator.hpp"

class QButtonGroup;
class QComboBox;
class QFrame;
class QLabel;
class QLineEdit;
class QPushButton;
class QListWidget;
class QToolButton;
class QTreeWidget;

namespace audcalc {

// One search bar for YouTube, Spotify and SoundCloud, with source filter
// chips, duration/sort filters, autocomplete history, and context-list playback.
class SearchView : public QWidget {
    Q_OBJECT

public:
    explicit SearchView(SearchAggregator* aggregator, QWidget* parent = nullptr);

    void focusSearch();
    void searchQuery(const QString& query);
    void showPasteLinkDialog();
    void highlightPlayingUid(const QString& uid);

protected:
    bool eventFilter(QObject* watched, QEvent* event) override;

signals:
    void playFromContextRequested(const audcalc::Track& track, const QList<audcalc::Track>& contextList, int index);
    void playNextRequested(const audcalc::Track& track);
    void addToQueueRequested(const QList<audcalc::Track>& tracks);
    void saveToPlaylistRequested(const QList<audcalc::Track>& tracks);
    void downloadRequested(const audcalc::Track& track, const QString& formatKey);
    void downloadPlaylistRequested(const QString& title, const QList<audcalc::Track>& tracks);

private:
    void startSearch();
    void applyFiltersAndSort();
    void populate(const QList<Track>& tracks);
    void refreshCompleter();
    void showHistoryPopup();
    void refreshHistoryPopup(const QString& filter = QString());
    QList<Source> selectedSources() const;
    QString defaultDownloadQuality() const;
    void showContextMenu(const QPoint& pos);
    void updateButtons();
    void playSelected();
    void downloadSelected();

    SearchAggregator* m_aggregator = nullptr;
    QLineEdit*        m_input = nullptr;
    QFrame*           m_historyPopup = nullptr;
    QListWidget*      m_historyList = nullptr;
    QToolButton*      m_clearHistoryBtn = nullptr;
    QPushButton*      m_searchButton = nullptr;
    QPushButton*      m_pasteButton = nullptr;
    QButtonGroup*     m_chips = nullptr;
    QComboBox*        m_durationFilter = nullptr;
    QComboBox*        m_sortCombo = nullptr;
    QTreeWidget*      m_tree = nullptr;
    QLabel*           m_status = nullptr;
    QPushButton*      m_playButton = nullptr;
    QPushButton*      m_queueButton = nullptr;
    QPushButton*      m_saveButton = nullptr;
    QPushButton*      m_downloadButton = nullptr;

    QList<Track>      m_allResults;
    QList<Track>      m_visibleTracks;
    QString           m_playingUid;
    quint64           m_activeSearch = 0;
    QTimer            m_debounce;
};

} // namespace audcalc
