#pragma once

#include <QDialog>

#include "core/UpdateChecker.hpp"

class QCheckBox;
class QComboBox;
class QLabel;
class QLineEdit;
class QListWidget;
class QPushButton;
class QSpinBox;
class QTextBrowser;
class QTreeWidget;

namespace audcalc {

class ToolsManager;

// Settings: general options, Plugins & Tools (installed / available), app updates and About.
class SettingsDialog : public QDialog {
    Q_OBJECT

public:
    SettingsDialog(ToolsManager* tools, UpdateChecker* updates, QWidget* parent = nullptr);

signals:
    void checkDependenciesRequested();
    void equalizerRequested();

private:
    QWidget* buildGeneralTab();
    QWidget* buildRepositoriesTab();
    QWidget* buildToolsTab();
    QWidget* buildUpdatesTab();
    void browseYtDlp();
    void browseDownloadDir();
    void rebuildTools();
    void showUpdateResult(const UpdateChecker::Result& result);
    void applyAndAccept();

    ToolsManager*  m_tools = nullptr;
    UpdateChecker* m_updates = nullptr;

    QListWidget* m_themeList = nullptr;
    QString      m_initialThemeId;
    QPushButton* m_languageButton = nullptr;
    QComboBox*   m_defaultMode = nullptr;
    QComboBox*   m_audioQuality = nullptr;
    QComboBox*   m_videoQuality = nullptr;
    QComboBox*   m_downloadFormat = nullptr;
    QComboBox*   m_spatialMode = nullptr;
    QCheckBox*   m_normalizeAudio = nullptr;
    QCheckBox*   m_minimizeToTray = nullptr;
    QLineEdit*   m_spotifyId = nullptr;
    QLineEdit*   m_spotifySecret = nullptr;
    QLineEdit*   m_ytDlp = nullptr;
    QLineEdit*   m_downloadDir = nullptr;
    QComboBox*   m_seekBarStyle = nullptr;
    QComboBox*   m_visualizerStyle = nullptr;
    QCheckBox*   m_showLyrics = nullptr;
    QSpinBox*    m_minAudioDurSec = nullptr;
    QListWidget* m_repoList = nullptr;

    QTreeWidget* m_toolsTree = nullptr;
    QLabel*      m_toolsStatus = nullptr;

    QLabel*       m_updateStatus = nullptr;
    QTextBrowser* m_updateNotes = nullptr;
    QPushButton*  m_checkUpdates = nullptr;
    QPushButton*  m_updateNow = nullptr;
};

} // namespace audcalc
