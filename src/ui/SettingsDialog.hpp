#pragma once

#include <QDialog>

class QComboBox;
class QLineEdit;
class QPushButton;

namespace audcalc {

// Theme, yt-dlp path, download folder, quality preferences and Spotify credentials.
class SettingsDialog : public QDialog {
    Q_OBJECT

public:
    explicit SettingsDialog(QWidget* parent = nullptr);

private:
    void browseYtDlp();
    void browseDownloadDir();
    void applyAndAccept();

    QComboBox* m_theme = nullptr;
    QPushButton* m_languageButton = nullptr;
    QComboBox* m_downloadFormat = nullptr;
    QComboBox* m_defaultMode = nullptr;
    QLineEdit* m_ytDlp = nullptr;
    QLineEdit* m_downloadDir = nullptr;
    QComboBox* m_audioQuality = nullptr;
    QComboBox* m_videoQuality = nullptr;
    QLineEdit* m_spotifyId = nullptr;
    QLineEdit* m_spotifySecret = nullptr;
    QLineEdit* m_spotifyToken = nullptr;
};

} // namespace audcalc
