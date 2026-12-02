#include "ui/SettingsDialog.hpp"

#include <QComboBox>
#include <QDialogButtonBox>
#include <QFileDialog>
#include <QCoreApplication>
#include <QFormLayout>
#include <QHBoxLayout>
#include <QLabel>
#include <QLineEdit>
#include <QPushButton>
#include <QVBoxLayout>

#include "core/ConfigManager.hpp"
#include "core/DownloadFormats.hpp"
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

SettingsDialog::SettingsDialog(QWidget* parent)
    : QDialog(parent)
{
    setWindowTitle(QStringLiteral("Settings"));
    setMinimumWidth(560);

    const ConfigManager& cfg = ConfigManager::instance();

    auto* root = new QVBoxLayout(this);
    auto* form = new QFormLayout;
    form->setFieldGrowthPolicy(QFormLayout::ExpandingFieldsGrow);
    form->setLabelAlignment(Qt::AlignRight);

    form->addRow(sectionLabel(QStringLiteral("Appearance and playback"), this));

    m_theme = new QComboBox(this);
    m_theme->addItem(QStringLiteral("Light (Warm Parchment and Antique Gold)"), QStringLiteral("light"));
    m_theme->addItem(QStringLiteral("Dark (Deep Navy and Cerulean)"), QStringLiteral("dark"));
    selectData(m_theme, cfg.theme());
    form->addRow(QStringLiteral("Theme:"), m_theme);

    // Language switcher: the button names the language it switches to (applies live, no restart).
    m_languageButton = new QPushButton(this);
    m_languageButton->setToolTip(QStringLiteral("Switch language / تبديل اللغة"));
    form->addRow(QStringLiteral("Language:"), m_languageButton);

    m_defaultMode = new QComboBox(this);
    m_defaultMode->addItem(QStringLiteral("Audio only (default)"), QStringLiteral("audio"));
    m_defaultMode->addItem(QStringLiteral("Video"), QStringLiteral("video"));
    selectData(m_defaultMode, cfg.defaultMode());
    m_defaultMode->setToolTip(QStringLiteral("Also changed by the Audio/Video button in the player bar (Ctrl+Shift+V)."));
    form->addRow(QStringLiteral("Playback mode:"), m_defaultMode);

    m_audioQuality = new QComboBox(this);
    m_audioQuality->addItem(QStringLiteral("Best available"), QStringLiteral("best"));
    m_audioQuality->addItem(QStringLiteral("High (up to 160 kbps)"), QStringLiteral("high"));
    m_audioQuality->addItem(QStringLiteral("Medium (up to 128 kbps)"), QStringLiteral("medium"));
    selectData(m_audioQuality, cfg.preferredAudioQuality());
    form->addRow(QStringLiteral("Audio quality:"), m_audioQuality);

    m_videoQuality = new QComboBox(this);
    m_videoQuality->addItem(QStringLiteral("360p"), QStringLiteral("360"));
    m_videoQuality->addItem(QStringLiteral("480p"), QStringLiteral("480"));
    m_videoQuality->addItem(QStringLiteral("720p"), QStringLiteral("720"));
    m_videoQuality->addItem(QStringLiteral("1080p"), QStringLiteral("1080"));
    m_videoQuality->addItem(QStringLiteral("Best available"), QStringLiteral("best"));
    selectData(m_videoQuality, cfg.preferredVideoQuality());
    form->addRow(QStringLiteral("Video quality:"), m_videoQuality);

    m_downloadFormat = new QComboBox(this);
    for (const DownloadFormat& f : downloadFormats()) {
        m_downloadFormat->addItem(f.label, f.key);
    }
    selectData(m_downloadFormat, cfg.downloadFormat());
    form->addRow(QStringLiteral("Default download format:"), m_downloadFormat);

    form->addRow(sectionLabel(QStringLiteral("Tools and storage"), this));

    auto* ytRow = new QHBoxLayout;
    m_ytDlp = new QLineEdit(cfg.ytDlpPath(), this);
    auto* ytBrowse = new QPushButton(QStringLiteral("Browse..."), this);
    ytRow->addWidget(m_ytDlp, 1);
    ytRow->addWidget(ytBrowse);
    form->addRow(QStringLiteral("yt-dlp:"), ytRow);

    auto* dirRow = new QHBoxLayout;
    m_downloadDir = new QLineEdit(cfg.downloadDir(), this);
    auto* dirBrowse = new QPushButton(QStringLiteral("Browse..."), this);
    dirRow->addWidget(m_downloadDir, 1);
    dirRow->addWidget(dirBrowse);
    form->addRow(QStringLiteral("Download folder:"), dirRow);

    form->addRow(sectionLabel(QStringLiteral("Spotify (search only; playback is matched to YouTube or SoundCloud)"), this));

    m_spotifyId = new QLineEdit(cfg.spotifyClientId(), this);
    m_spotifyId->setPlaceholderText(QStringLiteral("Client ID from developer.spotify.com"));
    form->addRow(QStringLiteral("Client ID:"), m_spotifyId);

    m_spotifySecret = new QLineEdit(cfg.spotifyClientSecret(), this);
    m_spotifySecret->setEchoMode(QLineEdit::Password);
    m_spotifySecret->setPlaceholderText(QStringLiteral("Client secret"));
    form->addRow(QStringLiteral("Client secret:"), m_spotifySecret);

    m_spotifyToken = new QLineEdit(cfg.spotifyAccessToken(), this);
    m_spotifyToken->setEchoMode(QLineEdit::Password);
    m_spotifyToken->setPlaceholderText(QStringLiteral("Optional user access token"));
    form->addRow(QStringLiteral("Access token:"), m_spotifyToken);

    root->addLayout(form);

    auto* hint = new QLabel(QStringLiteral("Spotify Premium is not required. Leave the Spotify fields empty "
                                           "to search YouTube and SoundCloud only."), this);
    hint->setObjectName(QStringLiteral("statusLabel"));
    hint->setWordWrap(true);
    root->addWidget(hint);

    // About and the mandatory responsibility notice.
    root->addWidget(sectionLabel(QStringLiteral("About"), this));
    auto* version = new QLabel(QStringLiteral("audcalc ") + QCoreApplication::applicationVersion(), this);
    root->addWidget(version);
    root->addWidget(new QLabel(QStringLiteral("Important notice:"), this));
    auto* notice = new QLabel(responsibilityNotice(), this);
    notice->setObjectName(QStringLiteral("noticeText"));
    notice->setLayoutDirection(Qt::RightToLeft);
    notice->setAlignment(Qt::AlignCenter);
    notice->setWordWrap(true);
    root->addWidget(notice);

    auto* buttons = new QDialogButtonBox(QDialogButtonBox::Ok | QDialogButtonBox::Cancel, this);
    root->addWidget(buttons);

    connect(ytBrowse, &QPushButton::clicked, this, [this]() { browseYtDlp(); });
    connect(dirBrowse, &QPushButton::clicked, this, [this]() { browseDownloadDir(); });
    connect(buttons, &QDialogButtonBox::accepted, this, [this]() { applyAndAccept(); });
    connect(buttons, &QDialogButtonBox::rejected, this, &QDialog::reject);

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
    });
    updateLanguageButton();
    Translator::instance().retranslate(this);
}

void SettingsDialog::browseYtDlp()
{
    const QString file = QFileDialog::getOpenFileName(this, QStringLiteral("Select the yt-dlp executable"),
                                                      m_ytDlp->text());
    if (!file.isEmpty()) {
        m_ytDlp->setText(file);
    }
}

void SettingsDialog::browseDownloadDir()
{
    const QString dir = QFileDialog::getExistingDirectory(this, QStringLiteral("Select the download folder"),
                                                          m_downloadDir->text());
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
    cfg.setSpotifyClientId(m_spotifyId->text());
    cfg.setSpotifyClientSecret(m_spotifySecret->text());
    cfg.setSpotifyAccessToken(m_spotifyToken->text());
    cfg.setTheme(m_theme->currentData().toString());
    cfg.save();
    accept();
}

} // namespace audcalc
