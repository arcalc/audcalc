#pragma once

#include <QList>
#include <QTimer>
#include <QWidget>

#include "core/Track.hpp"
#include "providers/SearchAggregator.hpp"

class QButtonGroup;
class QLabel;
class QLineEdit;
class QPushButton;
class QTreeWidget;

namespace audcalc {

// One search bar for YouTube, Spotify and SoundCloud, with source filter
// chips, a result list and a paste-link / offline-download dialog.
class SearchView : public QWidget {
    Q_OBJECT

public:
    explicit SearchView(SearchAggregator* aggregator, QWidget* parent = nullptr);

    void focusSearch();
    void showPasteLinkDialog();

signals:
    void playNowRequested(const audcalc::Track& track);
    void playAllRequested(const QList<audcalc::Track>& tracks);
    void addToQueueRequested(const QList<audcalc::Track>& tracks);
    void saveToPlaylistRequested(const QList<audcalc::Track>& tracks);
    void downloadRequested(const audcalc::Track& track, const QString& formatKey);
    void downloadPlaylistRequested(const QString& title, const QList<audcalc::Track>& tracks);

private:
    void startSearch();
    void populate(const QList<Track>& tracks);
    QList<Source> selectedSources() const;
    QString defaultDownloadQuality() const;
    void showContextMenu(const QPoint& pos);
    void updateButtons();
    void playSelected();
    void downloadSelected();

    SearchAggregator* m_aggregator = nullptr;
    QLineEdit*        m_input = nullptr;
    QPushButton*      m_searchButton = nullptr;
    QPushButton*      m_pasteButton = nullptr;
    QButtonGroup*     m_chips = nullptr;
    QTreeWidget*      m_tree = nullptr;
    QLabel*           m_status = nullptr;
    QPushButton*      m_playButton = nullptr;
    QPushButton*      m_queueButton = nullptr;
    QPushButton*      m_saveButton = nullptr;
    QPushButton*      m_downloadButton = nullptr;
    quint64           m_activeSearch = 0;
    QTimer            m_debounce;
};

} // namespace audcalc
