#pragma once

#include <QDialog>
#include <QList>

#include "core/Track.hpp"

class QCheckBox;
class QComboBox;
class QLineEdit;
class QPushButton;
class QTreeWidget;

namespace audcalc {

// Options for downloading a whole playlist: format, subfolder name and which tracks.
class PlaylistDownloadDialog : public QDialog {
    Q_OBJECT

public:
    PlaylistDownloadDialog(const QString& title, const QList<Track>& tracks, QWidget* parent = nullptr);

    QList<Track> selectedTracks() const;
    QString formatKey() const;
    bool useSubfolder() const;
    QString subfolderName() const;

private:
    void updateButton();

    QTreeWidget* m_tree = nullptr;
    QComboBox*   m_format = nullptr;
    QCheckBox*   m_useFolder = nullptr;
    QLineEdit*   m_folder = nullptr;
    QPushButton* m_download = nullptr;
};

} // namespace audcalc
