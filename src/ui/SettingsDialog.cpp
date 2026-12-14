#include "ui/SettingsDialog.hpp"

#include <QApplication>
#include <QCheckBox>
#include <QComboBox>
#include <QCoreApplication>
#include <QDialogButtonBox>
#include <QFileDialog>
#include <QFormLayout>
#include <QHBoxLayout>
#include <QHeaderView>
#include <QDesktopServices>
#include <QDir>
#include <QLabel>
#include <QLineEdit>
#include <QListWidget>
#include <QMessageBox>
#include <QInputDialog>
#include <QPushButton>
#include <QSpinBox>
#include <QSignalBlocker>
#include <QSize>
#include <QTabWidget>
#include <QTextBrowser>
#include <QTreeWidget>
#include <QUrl>
#include <QVBoxLayout>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include <QFile>
#include "core/ThemeManager.h"
#include "core/DownloadFormats.hpp"
#include "core/ToolsManager.hpp"
#include "core/Translator.hpp"
#include "ui/Notice.hpp"

namespace audcalc {

namespace {

void selectData(QComboBox* combo, const QString& value)
{
    const int index = combo->findData(value);
    combo->setCurrentIndex(index >= 0 ? index : 0);
}

QLabel* sectionLabel(const QString& text, QWidget* parent)
{
    auto* label = new QLabel(text, parent);
    label->setObjectName(QStringLiteral("sectionLabel"));
    return label;
}

} // namespace

SettingsDialog::SettingsDialog(ToolsManager* tools, UpdateChecker* updates, QWidget* parent)
    : QDialog(parent)
    , m_tools(tools)
    , m_updates(updates)
{
    setWindowTitle(QStringLiteral("Settings"));
    resize(760, 640);

    auto* root = new QVBoxLayout(this);
    auto* tabs = new QTabWidget(this);
    tabs->addTab(buildGeneralTab(), QStringLiteral("General"));
    tabs->addTab(buildRepositoriesTab(), QStringLiteral("Audio Repositories"));
    tabs->addTab(buildToolsTab(), QStringLiteral("Plugins & Tools"));
    tabs->addTab(buildUpdatesTab(), QStringLiteral("App Updates"));
    root->addWidget(tabs, 1);

    auto* buttons = new QDialogButtonBox(QDialogButtonBox::Ok | QDialogButtonBox::Cancel, this);
    root->addWidget(buttons);
    m_initialThemeId = ThemeManager::instance().currentThemeId();
    connect(buttons, &QDialogButtonBox::accepted, this, [this]() { applyAndAccept(); });
    connect(buttons, &QDialogButtonBox::rejected, this, &QDialog::reject);
    connect(this, &QDialog::finished, this, [this](int result) {
        if (result != QDialog::Accepted) {
            ThemeManager::instance().applyTheme(m_initialThemeId, true);
        }
    });

    const auto updateLanguageButton = [this]() {
        m_languageButton->setText(Translator::instance().isArabic() ? QStringLiteral("English")
                                                                    : QString::fromUtf8("العربية"));
    };
    connect(m_languageButton, &QPushButton::clicked, this, []() {
        Translator& t = Translator::instance();
        t.setLanguage(t.isArabic() ? QStringLiteral("en") : QStringLiteral("ar"));
    });
    connect(&Translator::instance(), &Translator::languageChanged, this, [this, updateLanguageButton]() {
        Translator::instance().retranslate(this);
        updateLanguageButton();
        rebuildTools();
    });
    updateLanguageButton();
    rebuildTools();
    Translator::instance().retranslate(this);
}

QWidget* SettingsDialog::buildGeneralTab()
{
    const ConfigManager& cfg = ConfigManager::instance();
    auto* page = new QWidget(this);
    auto* form = new QFormLayout(page);
    form->setFieldGrowthPolicy(QFormLayout::ExpandingFieldsGrow);
    form->setLabelAlignment(Qt::AlignRight);

    form->addRow(sectionLabel(QStringLiteral("Appearance and playback"), page));

    auto* themeBox = new QVBoxLayout;
    themeBox->setSpacing(6);

    m_themeList = new QListWidget(page);
    m_themeList->setIconSize(QSize(44, 18));
    m_themeList->setMinimumHeight(185);
    m_themeList->setMaximumHeight(220);

    const auto populateThemes = [this]() {
        const QSignalBlocker blocker(m_themeList);
        m_themeList->clear();
        const ThemeManager& tm = ThemeManager::instance();
        const QString activeId = tm.currentThemeId();
        for (const ThemeDefinition& t : tm.themes()) {
            const QString modeTag = t.isDark ? QStringLiteral("Dark") : QStringLiteral("Light");
            auto* item = new QListWidgetItem(
                ThemeManager::createSwatchIcon(t, 44, 18),
                QStringLiteral("%1  [%2]").arg(t.name, modeTag),
                m_themeList);
            item->setData(Qt::UserRole, t.id);
            m_themeList->addItem(item);
            if (t.id == activeId) {
                m_themeList->setCurrentItem(item);
            }
        }
    };
    populateThemes();

    connect(m_themeList, &QListWidget::currentItemChanged, this, [](QListWidgetItem* current) {
        if (!current) {
            return;
        }
        const QString id = current->data(Qt::UserRole).toString();
        if (!id.isEmpty()) {
            ThemeManager::instance().applyTheme(id, false);
        }
    });

    auto* themeBtnRow = new QHBoxLayout;
    auto* openThemesDir = new QPushButton(QStringLiteral("Custom Themes Folder..."), page);
    auto* reloadThemesBtn = new QPushButton(QStringLiteral("Reload Themes"), page);
    themeBtnRow->addWidget(openThemesDir);
    themeBtnRow->addWidget(reloadThemesBtn);
    themeBtnRow->addStretch(1);

    connect(openThemesDir, &QPushButton::clicked, this, []() {
        const QString dir = ThemeManager::customThemesDir();
        QDir().mkpath(dir);
        QDesktopServices::openUrl(QUrl::fromLocalFile(dir));
    });
    connect(reloadThemesBtn, &QPushButton::clicked, this, [populateThemes]() {
        ThemeManager::instance().reloadThemes();
        populateThemes();
    });

    themeBox->addWidget(m_themeList);
    themeBox->addLayout(themeBtnRow);
    form->addRow(QStringLiteral("Theme:"), themeBox);

    m_languageButton = new QPushButton(page);
    m_languageButton->setToolTip(QStringLiteral("Switch language / تبديل اللغة"));
    form->addRow(QStringLiteral("Language:"), m_languageButton);

    m_defaultMode = new QComboBox(page);
    m_defaultMode->addItem(QStringLiteral("Audio only (default)"), QStringLiteral("audio"));
    m_defaultMode->addItem(QStringLiteral("Video"), QStringLiteral("video"));
    selectData(m_defaultMode, cfg.defaultMode());
    m_defaultMode->setToolTip(QStringLiteral("Also changed by the Audio/Video button in the player bar (Ctrl+Shift+V)."));
    form->addRow(QStringLiteral("Playback mode:"), m_defaultMode);

    m_audioQuality = new QComboBox(page);
    m_audioQuality->addItem(QStringLiteral("Best available"), QStringLiteral("best"));
    m_audioQuality->addItem(QStringLiteral("High (up to 160 kbps)"), QStringLiteral("high"));
    m_audioQuality->addItem(QStringLiteral("Medium (up to 128 kbps)"), QStringLiteral("medium"));
    selectData(m_audioQuality, cfg.preferredAudioQuality());
    form->addRow(QStringLiteral("Audio quality:"), m_audioQuality);

    m_videoQuality = new QComboBox(page);
    m_videoQuality->addItem(QStringLiteral("360p"), QStringLiteral("360"));
    m_videoQuality->addItem(QStringLiteral("480p"), QStringLiteral("480"));
    m_videoQuality->addItem(QStringLiteral("720p"), QStringLiteral("720"));
    m_videoQuality->addItem(QStringLiteral("1080p"), QStringLiteral("1080"));
    m_videoQuality->addItem(QStringLiteral("Best available"), QStringLiteral("best"));
    selectData(m_videoQuality, cfg.preferredVideoQuality());
    form->addRow(QStringLiteral("Video quality:"), m_videoQuality);

    m_downloadFormat = new QComboBox(page);
    for (const DownloadFormat& f : downloadFormats()) {
        m_downloadFormat->addItem(f.label, f.key);
    }
    selectData(m_downloadFormat, cfg.downloadFormat());
    form->addRow(QStringLiteral("Default download format:"), m_downloadFormat);



    m_spatialMode = new QComboBox(page);
    m_spatialMode->addItem(i18n("Off"), QStringLiteral("off"));
    m_spatialMode->addItem(i18n("3D Surround"), QStringLiteral("surround"));
    m_spatialMode->addItem(i18n("8D Spatial"), QStringLiteral("8d"));
    selectData(m_spatialMode, cfg.spatialMode());
    form->addRow(i18n("Spatial audio:"), m_spatialMode);

    m_normalizeAudio = new QCheckBox(i18n("Normalize volume across sources (loudnorm)"), page);
    m_normalizeAudio->setChecked(cfg.normalizeAudio());
    form->addRow(m_normalizeAudio);

    m_minimizeToTray = new QCheckBox(i18n("Minimize to system tray on close"), page);
    m_minimizeToTray->setChecked(cfg.minimizeToTray());
    form->addRow(m_minimizeToTray);

    auto* eqBtn = new QPushButton(i18n("Open Graphic Equalizer..."), page);
    connect(eqBtn, &QPushButton::clicked, this, &SettingsDialog::equalizerRequested);
    form->addRow(i18n("Equalizer:"), eqBtn);

    m_seekBarStyle = new QComboBox(page);
    m_seekBarStyle->addItem(i18n("Regular"), QStringLiteral("regular"));
    m_seekBarStyle->addItem(i18n("Waveform"), QStringLiteral("waveform"));
    m_seekBarStyle->addItem(i18n("Pill"), QStringLiteral("pill"));
    m_seekBarStyle->addItem(i18n("Segmented"), QStringLiteral("segmented"));
    selectData(m_seekBarStyle, cfg.seekBarStyle());
    form->addRow(i18n("Seek bar style:"), m_seekBarStyle);

    m_visualizerStyle = new QComboBox(page);
    m_visualizerStyle->addItem(i18n("Wave"), QStringLiteral("wave"));
    m_visualizerStyle->addItem(i18n("Bars"), QStringLiteral("bars"));
    m_visualizerStyle->addItem(i18n("Ring"), QStringLiteral("ring"));
    m_visualizerStyle->addItem(i18n("Spectrum"), QStringLiteral("spectrum"));
    selectData(m_visualizerStyle, cfg.visualizerStyle());
    form->addRow(i18n("Visualizer style:"), m_visualizerStyle);

    m_showLyrics = new QCheckBox(i18n("Show Lyrics button & panel in Now Playing"), page);
    m_showLyrics->setChecked(cfg.showLyricsInPlayer());
    form->addRow(QString(), m_showLyrics);

    m_minAudioDurSec = new QSpinBox(page);
    m_minAudioDurSec->setRange(0, 300);
    m_minAudioDurSec->setSuffix(QStringLiteral(" s"));
    m_minAudioDurSec->setValue(cfg.minAudioDurationSec());
    form->addRow(i18n("Hide short audio (< sec):"), m_minAudioDurSec);

    form->addRow(sectionLabel(QStringLiteral("Tools and storage"), page));

    auto* ytRow = new QHBoxLayout;
    m_ytDlp = new QLineEdit(cfg.ytDlpPath(), page);
    m_ytDlp->setLayoutDirection(Qt::LeftToRight);
    auto* ytBrowse = new QPushButton(QStringLiteral("Browse..."), page);
    ytRow->addWidget(m_ytDlp, 1);
    ytRow->addWidget(ytBrowse);
    form->addRow(QStringLiteral("yt-dlp:"), ytRow);

    auto* dirRow = new QHBoxLayout;
    m_downloadDir = new QLineEdit(cfg.downloadDir(), page);
    m_downloadDir->setLayoutDirection(Qt::LeftToRight);
    auto* dirBrowse = new QPushButton(QStringLiteral("Browse..."), page);
    dirRow->addWidget(m_downloadDir, 1);
    dirRow->addWidget(dirBrowse);
    form->addRow(QStringLiteral("Download folder:"), dirRow);

    form->addRow(sectionLabel(i18n("Spotify (optional API keys)"), page));
    m_spotifyId = new QLineEdit(cfg.spotifyClientId(), page);
    m_spotifyId->setLayoutDirection(Qt::LeftToRight);
    m_spotifyId->setPlaceholderText(QStringLiteral("Client ID from developer.spotify.com"));
    form->addRow(QStringLiteral("Client ID:"), m_spotifyId);

    m_spotifySecret = new QLineEdit(cfg.spotifyClientSecret(), page);
    m_spotifySecret->setEchoMode(QLineEdit::PasswordEchoOnEdit);
    m_spotifySecret->setLayoutDirection(Qt::LeftToRight);
    m_spotifySecret->setPlaceholderText(QStringLiteral("Client secret"));
    form->addRow(QStringLiteral("Client secret:"), m_spotifySecret);

    auto* hint = new QLabel(QStringLiteral("No accounts or API keys are needed. Spotify links are read from public pages and matched to YouTube Music, YouTube or SoundCloud."), page);
    hint->setObjectName(QStringLiteral("statusLabel"));
    hint->setWordWrap(true);
    form->addRow(hint);

    connect(ytBrowse, &QPushButton::clicked, this, [this]() { browseYtDlp(); });
    connect(dirBrowse, &QPushButton::clicked, this, [this]() { browseDownloadDir(); });
    return page;
}


QWidget* SettingsDialog::buildRepositoriesTab()
{
    auto* page = new QWidget(this);
    auto* lay = new QVBoxLayout(page);

    lay->addWidget(sectionLabel(i18n("Audio Repositories & Sources"), page));
    auto* hint = new QLabel(i18n("Enable/disable repositories, reorder priority, or add custom endpoints / Archive.org collections. Quran & Lectures suggestions sync stays active automatically."), page);
    hint->setObjectName(QStringLiteral("statusLabel"));
    hint->setWordWrap(true);
    lay->addWidget(hint);

    m_repoList = new QListWidget(page);
    const auto repos = ConfigManager::instance().repositories();
    for (const AudioRepositoryConfig& r : repos) {
        auto* item = new QListWidgetItem(QStringLiteral("%1  [%2]  —  %3").arg(r.name, r.type, r.endpointUrl), m_repoList);
        item->setFlags(item->flags() | Qt::ItemIsUserCheckable);
        item->setCheckState(r.enabled ? Qt::Checked : Qt::Unchecked);
        item->setData(Qt::UserRole, r.toJson());
        m_repoList->addItem(item);
    }
    lay->addWidget(m_repoList, 1);

    auto* btnRow = new QHBoxLayout;
    auto* addBtn = new QPushButton(i18n("Add Custom / Archive Collection"), page);
    auto* upBtn = new QPushButton(i18n("Move Up"), page);
    auto* downBtn = new QPushButton(i18n("Move Down"), page);
    auto* delBtn = new QPushButton(i18n("Remove"), page);
    btnRow->addWidget(addBtn);
    btnRow->addStretch();
    btnRow->addWidget(upBtn);
    btnRow->addWidget(downBtn);
    btnRow->addWidget(delBtn);
    lay->addLayout(btnRow);

    connect(addBtn, &QPushButton::clicked, this, [this]() {
        bool ok = false;
        const QString name = QInputDialog::getText(this, i18n("Add Audio Repository"),
                                                   i18n("Display Name:"), QLineEdit::Normal, QString(), &ok).trimmed();
        if (!ok || name.isEmpty()) return;
        const QString url = QInputDialog::getText(this, i18n("Add Audio Repository"),
                                                  i18n("Endpoint URL or Archive.org Collection ID:"), QLineEdit::Normal,
                                                  QStringLiteral("https://archive.org"), &ok).trimmed();
        if (!ok || url.isEmpty()) return;
        AudioRepositoryConfig r;
        r.id = QStringLiteral("custom_") + QString::number(m_repoList->count() + 1);
        r.name = name;
        r.type = url.startsWith(QLatin1String("http")) ? QStringLiteral("custom") : QStringLiteral("archive_org");
        r.endpointUrl = url.startsWith(QLatin1String("http")) ? url : QStringLiteral("https://archive.org/details/") + url;
        r.collectionId = url.startsWith(QLatin1String("http")) ? QString() : url;
        r.enabled = true;
        r.priority = m_repoList->count() + 1;
        auto* item = new QListWidgetItem(QStringLiteral("%1  [%2]  —  %3").arg(r.name, r.type, r.endpointUrl), m_repoList);
        item->setFlags(item->flags() | Qt::ItemIsUserCheckable);
        item->setCheckState(Qt::Checked);
        item->setData(Qt::UserRole, r.toJson());
        m_repoList->addItem(item);
    });
    connect(upBtn, &QPushButton::clicked, this, [this]() {
        const int row = m_repoList->currentRow();
        if (row > 0) {
            QListWidgetItem* item = m_repoList->takeItem(row);
            m_repoList->insertItem(row - 1, item);
            m_repoList->setCurrentRow(row - 1);
        }
    });
    connect(downBtn, &QPushButton::clicked, this, [this]() {
        const int row = m_repoList->currentRow();
        if (row >= 0 && row < m_repoList->count() - 1) {
            QListWidgetItem* item = m_repoList->takeItem(row);
            m_repoList->insertItem(row + 1, item);
            m_repoList->setCurrentRow(row + 1);
        }
    });
    connect(delBtn, &QPushButton::clicked, this, [this]() {
        const int row = m_repoList->currentRow();
        if (row >= 0) delete m_repoList->takeItem(row);
    });
    return page;
}

QWidget* SettingsDialog::buildToolsTab()
{
    auto* page = new QWidget(this);
    auto* layout = new QVBoxLayout(page);

    layout->addWidget(sectionLabel(QStringLiteral("Plugins & Tools"), page));
    auto* intro = new QLabel(QStringLiteral("Tools are downloaded from their official GitHub releases into audcalc's own folder. No administrator rights are needed."), page);
    intro->setObjectName(QStringLiteral("statusLabel"));
    intro->setWordWrap(true);
    layout->addWidget(intro);

    m_toolsTree = new QTreeWidget(page);
    m_toolsTree->setColumnCount(5);
    m_toolsTree->setHeaderLabels({QStringLiteral("Name"), QStringLiteral("Version"), QStringLiteral("Location"),
                                  QStringLiteral("Status"), QStringLiteral("Action")});
    m_toolsTree->setRootIsDecorated(true);
    m_toolsTree->setAlternatingRowColors(true);
    m_toolsTree->setSelectionMode(QAbstractItemView::NoSelection);
    m_toolsTree->header()->setSectionResizeMode(0, QHeaderView::ResizeToContents);
    m_toolsTree->header()->setSectionResizeMode(1, QHeaderView::ResizeToContents);
    m_toolsTree->header()->setSectionResizeMode(2, QHeaderView::Stretch);
    m_toolsTree->header()->setSectionResizeMode(3, QHeaderView::ResizeToContents);
    m_toolsTree->header()->setSectionResizeMode(4, QHeaderView::ResizeToContents);
    layout->addWidget(m_toolsTree, 1);

    m_toolsStatus = new QLabel(page);
    m_toolsStatus->setObjectName(QStringLiteral("statusLabel"));
    m_toolsStatus->setWordWrap(true);
    layout->addWidget(m_toolsStatus);

    auto* row = new QHBoxLayout;
    auto* check = new QPushButton(QStringLiteral("Check Dependencies"), page);
    check->setObjectName(QStringLiteral("primaryButton"));
    row->addWidget(check);
    row->addStretch(1);
    layout->addLayout(row);

    connect(check, &QPushButton::clicked, this, [this]() { emit checkDependenciesRequested(); });
    connect(m_tools, &ToolsManager::toolsChanged, this, [this]() { rebuildTools(); });
    connect(m_tools, &ToolsManager::installProgress, this, [this](const QString& id, int percent, const QString& message) {
        for (int g = 0; g < m_toolsTree->topLevelItemCount(); ++g) {
            QTreeWidgetItem* group = m_toolsTree->topLevelItem(g);
            for (int i = 0; i < group->childCount(); ++i) {
                QTreeWidgetItem* item = group->child(i);
                if (item->data(0, Qt::UserRole).toString() == id) {
                    item->setText(3, QStringLiteral("%1 %2%").arg(message).arg(percent));
                }
            }
        }
    });
    connect(m_tools, &ToolsManager::installFinished, this, [this](const QString& id, bool ok, const QString& message) {
        const ToolsManager::Tool* t = m_tools->tool(id);
        const QString name = t ? t->name : id;
        m_toolsStatus->setText(ok ? i18n("Installed %1.").arg(name)
                                  : i18n("Could not install %1: %2").arg(name, message));
    });
    m_tools->refresh();
    return page;
}

void SettingsDialog::rebuildTools()
{
    m_toolsTree->clear();
    auto* installed = new QTreeWidgetItem(m_toolsTree);
    installed->setText(0, i18n("Installed Plugins & Tools"));
    auto* available = new QTreeWidgetItem(m_toolsTree);
    available->setText(0, i18n("Available to Install"));
    for (QTreeWidgetItem* group : {installed, available}) {
        QFont f = group->font(0);
        f.setBold(true);
        group->setFont(0, f);
    }

    for (const ToolsManager::Tool& t : m_tools->tools()) {
        auto* row = new QTreeWidgetItem(t.installed ? installed : available);
        row->setData(0, Qt::UserRole, t.id);
        row->setText(0, t.name);
        row->setText(1, t.version);
        row->setText(2, t.path);
        row->setToolTip(2, t.path);
        row->setTextAlignment(1, Qt::AlignLeft | Qt::AlignVCenter);
        row->setTextAlignment(2, Qt::AlignLeft | Qt::AlignVCenter);

        if (t.installed) {
            row->setText(3, i18n("Installed") + QLatin1Char(' ') + QChar(0x2713));
            if (t.managed || t.installable) {
                auto* update = new QPushButton(i18n("Update"), m_toolsTree);
                const QString id = t.id;
                connect(update, &QPushButton::clicked, this, [this, id]() { m_tools->install(id); });
                m_toolsTree->setItemWidget(row, 4, update);
            }
        } else if (t.installable) {
            row->setText(3, i18n("Not installed"));
            auto* download = new QPushButton(i18n("Download"), m_toolsTree);
            const QString id = t.id;
            connect(download, &QPushButton::clicked, this, [this, id]() { m_tools->install(id); });
            m_toolsTree->setItemWidget(row, 4, download);
        } else {
            row->setText(3, i18n("Not installed"));
            row->setToolTip(3, t.note);
            row->setText(4, i18n("Use your package manager"));
        }
    }
    installed->setExpanded(true);
    available->setExpanded(true);
}

QWidget* SettingsDialog::buildUpdatesTab()
{
    auto* page = new QWidget(this);
    auto* layout = new QVBoxLayout(page);

    layout->addWidget(sectionLabel(QStringLiteral("App Updates"), page));
    auto* version = new QLabel(i18n("Current version: %1").arg(UpdateChecker::currentVersion()), page);
    version->setLayoutDirection(Qt::LeftToRight);
    layout->addWidget(version);

    m_updateStatus = new QLabel(page);
    m_updateStatus->setWordWrap(true);
    layout->addWidget(m_updateStatus);

    m_updateNotes = new QTextBrowser(page);
    m_updateNotes->setOpenExternalLinks(true);
    layout->addWidget(m_updateNotes, 1);

    auto* row = new QHBoxLayout;
    m_checkUpdates = new QPushButton(QStringLiteral("Check for updates"), page);
    m_updateNow = new QPushButton(QStringLiteral("Update Now"), page);
    m_updateNow->setObjectName(QStringLiteral("primaryButton"));
    m_updateNow->setEnabled(false);
    row->addWidget(m_checkUpdates);
    row->addWidget(m_updateNow);
    row->addStretch(1);
    layout->addLayout(row);

    layout->addWidget(sectionLabel(QStringLiteral("About"), page));
    layout->addWidget(new QLabel(QStringLiteral("Important notice:"), page));
    auto* notice = new QLabel(responsibilityNotice(), page);
    notice->setObjectName(QStringLiteral("noticeText"));
    notice->setLayoutDirection(Qt::RightToLeft);
    notice->setAlignment(Qt::AlignCenter);
    notice->setWordWrap(true);
    layout->addWidget(notice);

    auto* backupRow = new QHBoxLayout;
    auto* exportBtn = new QPushButton(i18n("Export Backup..."), page);
    auto* importBtn = new QPushButton(i18n("Import Backup..."), page);
    backupRow->addWidget(exportBtn);
    backupRow->addWidget(importBtn);
    backupRow->addStretch(1);
    layout->addLayout(backupRow);

    connect(exportBtn, &QPushButton::clicked, this, [this]() {
        const QString path = QFileDialog::getSaveFileName(
            this, i18n("Export Backup"), QStringLiteral("audcalc-v3.7.0.audcalc-backup.json"),
            QStringLiteral("audcalc Backup (*.audcalc-backup.json *.json)"));
        if (path.isEmpty()) return;
        QFile f(path);
        if (f.open(QIODevice::WriteOnly)) {
            f.write(DatabaseManager::instance().exportBackupJson());
            f.close();
            QMessageBox::information(this, i18n("Export Backup"), i18n("Backup exported successfully."));
        }
    });
    connect(importBtn, &QPushButton::clicked, this, [this]() {
        const QString path = QFileDialog::getOpenFileName(
            this, i18n("Import Backup"), QString(),
            QStringLiteral("audcalc Backup (*.audcalc-backup.json *.json)"));
        if (path.isEmpty()) return;
        QFile f(path);
        if (f.open(QIODevice::ReadOnly)) {
            QString err;
            if (DatabaseManager::instance().importBackupJson(f.readAll(), &err)) {
                QMessageBox::information(this, i18n("Import Backup"), i18n("Backup imported successfully."));
            } else {
                QMessageBox::warning(this, i18n("Import Backup"), err);
            }
        }
    });

    auto* devCard = new QLabel(
        QStringLiteral("<div style='padding:8px;'>"
                       "<span style='font-size:15px;font-weight:bold;'>mahmoud elsheikh</span> "
                       "<span style='font-size:11px;opacity:0.75;'>arcalc</span><br/>"
                       "<a href='https://arcalc.github.io/arcalc/'>https://arcalc.github.io/arcalc/</a>"
                       "</div>"),
        page);
    devCard->setOpenExternalLinks(true);
    devCard->setAlignment(Qt::AlignCenter);
    layout->addWidget(devCard);

    connect(m_checkUpdates, &QPushButton::clicked, this, [this]() {
        m_checkUpdates->setEnabled(false);
        m_updateStatus->setText(i18n("Checking GitHub..."));
        m_updates->check();
    });
    connect(m_updates, &UpdateChecker::finished, this, [this](const UpdateChecker::Result& r) {
        m_checkUpdates->setEnabled(true);
        showUpdateResult(r);
    });
    connect(m_updateNow, &QPushButton::clicked, this, [this]() {
        const auto answer = QMessageBox::question(this, i18n("Update Now"),
            i18n("audcalc will close and the updater will run in a terminal window. Continue?"));
        if (answer != QMessageBox::Yes) {
            return;
        }
        QString error;
        if (UpdateChecker::launchUpdater(&error)) {
            QApplication::quit();
        } else {
            QMessageBox::warning(this, i18n("Update Now"), error);
        }
    });
    return page;
}

void SettingsDialog::showUpdateResult(const UpdateChecker::Result& r)
{
    if (!r.error.isEmpty()) {
        m_updateStatus->setText(i18n("Could not check for updates: %1").arg(r.error));
        m_updateNow->setEnabled(false);
        return;
    }
    const QString latest = r.hasRelease ? r.latestTag : r.mainVersion;
    m_updateStatus->setText(r.updateAvailable ? i18n("A newer version is available: %1").arg(latest)
                                              : i18n("audcalc is up to date (latest: %1).").arg(latest));
    m_updateNow->setEnabled(r.updateAvailable);
    if (!r.notes.isEmpty()) {
        m_updateNotes->setMarkdown(r.notes);
    } else {
        m_updateNotes->clear();
    }
}

void SettingsDialog::browseYtDlp()
{
    const QString file = QFileDialog::getOpenFileName(this, i18n("Select the yt-dlp executable"), m_ytDlp->text());
    if (!file.isEmpty()) {
        m_ytDlp->setText(file);
    }
}

void SettingsDialog::browseDownloadDir()
{
    const QString dir = QFileDialog::getExistingDirectory(this, i18n("Select the download folder"), m_downloadDir->text());
    if (!dir.isEmpty()) {
        m_downloadDir->setText(dir);
    }
}

void SettingsDialog::applyAndAccept()
{
    ConfigManager& cfg = ConfigManager::instance();
    cfg.setYtDlpPath(m_ytDlp->text());
    cfg.setDownloadDir(m_downloadDir->text().trimmed());
    cfg.setPreferredAudioQuality(m_audioQuality->currentData().toString());
    cfg.setPreferredVideoQuality(m_videoQuality->currentData().toString());
    cfg.setDefaultMode(m_defaultMode->currentData().toString());
    cfg.setDownloadFormat(m_downloadFormat->currentData().toString());
    cfg.setSpatialMode(m_spatialMode->currentData().toString());
    cfg.setNormalizeAudio(m_normalizeAudio->isChecked());
    cfg.setMinimizeToTray(m_minimizeToTray->isChecked());
    cfg.setSpotifyClientId(m_spotifyId->text());
    cfg.setSpotifyClientSecret(m_spotifySecret->text());
    cfg.setSeekBarStyle(m_seekBarStyle->currentData().toString());
    cfg.setVisualizerStyle(m_visualizerStyle->currentData().toString());
    cfg.setShowLyricsInPlayer(m_showLyrics->isChecked());
    cfg.setMinAudioDurationSec(m_minAudioDurSec->value());
    if (m_repoList) {
        QList<AudioRepositoryConfig> repos;
        for (int i = 0; i < m_repoList->count(); ++i) {
            QListWidgetItem* it = m_repoList->item(i);
            AudioRepositoryConfig r = AudioRepositoryConfig::fromJson(it->data(Qt::UserRole).toJsonObject());
            r.enabled = (it->checkState() == Qt::Checked);
            r.priority = i + 1;
            repos.append(r);
        }
        cfg.setRepositories(repos);
    }
    if (QListWidgetItem* item = m_themeList->currentItem()) {
        const QString id = item->data(Qt::UserRole).toString();
        ThemeManager::instance().applyTheme(id, true);
        cfg.setTheme(id);
    }
    cfg.save();
    accept();
}

} // namespace audcalc
