#include "core/ThemeManager.h"

#include <QApplication>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <QPainter>
#include <QPixmap>
#include <QSettings>
#include <QStandardPaths>

#include "core/ConfigManager.hpp"

namespace audcalc {

namespace {

const QString kSettingsGroup = QStringLiteral("appearance");
const QString kSettingsKey   = QStringLiteral("appearance/theme");

QString readToken(const QJsonObject& obj, const QString& key, const QString& fallback)
{
    const QString v = obj.value(key).toString().trimmed();
    return v.isEmpty() ? fallback : v;
}

ThemeDefinition makeTheme(const QString& id,
                          const QString& name,
                          bool isDark,
                          const QString& bgPrimary,
                          const QString& bgSecondary,
                          const QString& bgElevated,
                          const QString& bgInput,
                          const QString& textPrimary,
                          const QString& textSecondary,
                          const QString& textMuted,
                          const QString& accent,
                          const QString& accentHover,
                          const QString& accentText,
                          const QString& border,
                          const QString& borderFocus,
                          const QString& success,
                          const QString& warning,
                          const QString& error)
{
    ThemeDefinition t;
    t.id            = id;
    t.name          = name;
    t.isDark        = isDark;
    t.bgPrimary     = bgPrimary;
    t.bgSecondary   = bgSecondary;
    t.bgElevated    = bgElevated;
    t.bgInput       = bgInput;
    t.textPrimary   = textPrimary;
    t.textSecondary = textSecondary;
    t.textMuted     = textMuted;
    t.accent        = accent;
    t.accentHover   = accentHover;
    t.accentText    = accentText;
    t.border        = border;
    t.borderFocus   = borderFocus;
    t.success       = success;
    t.warning       = warning;
    t.error         = error;
    return t;
}

} // namespace

ThemeManager& ThemeManager::instance()
{
    static ThemeManager* inst = new ThemeManager(QCoreApplication::instance());
    return *inst;
}

ThemeManager::ThemeManager(QObject* parent)
    : QObject(parent)
{
    reloadThemes();
}

QString ThemeManager::normalizeThemeId(const QString& id)
{
    const QString trimmed = id.trimmed();
    if (trimmed.isEmpty() || trimmed == QLatin1String("light")) {
        return QStringLiteral("warm-parchment");
    }
    if (trimmed == QLatin1String("dark")) {
        return QStringLiteral("deep-navy");
    }
    return trimmed;
}

QString ThemeManager::customThemesDir()
{
    const QString base = QStandardPaths::writableLocation(QStandardPaths::AppConfigLocation);
    return QDir::cleanPath(base + QStringLiteral("/themes"));
}

void ThemeManager::reloadThemes()
{
    m_themes.clear();
    loadBuiltInThemes();
    loadCustomThemes();
    if (!m_current.isValid() && !m_themes.isEmpty()) {
        m_current = m_themes.first();
    }
    emit themesReloaded();
}

void ThemeManager::loadBuiltInThemes()
{
    // 1. Warm Parchment & Antique Gold (Light)
    m_themes.append(makeTheme(
        QStringLiteral("warm-parchment"),
        QStringLiteral("Warm Parchment & Antique Gold"),
        false,
        QStringLiteral("#FBF6DC"), // bgPrimary
        QStringLiteral("#F3ECC8"), // bgSecondary
        QStringLiteral("#EAE0B4"), // bgElevated
        QStringLiteral("#FFFDF0"), // bgInput
        QStringLiteral("#2B2416"), // textPrimary
        QStringLiteral("#5C4A22"), // textSecondary
        QStringLiteral("#8E7B4E"), // textMuted
        QStringLiteral("#7A5C14"), // accent
        QStringLiteral("#916E1A"), // accentHover
        QStringLiteral("#FBF6DC"), // accentText
        QStringLiteral("#D4C89A"), // border
        QStringLiteral("#7A5C14"), // borderFocus
        QStringLiteral("#2E7D32"), // success
        QStringLiteral("#B26A00"), // warning
        QStringLiteral("#B71C1C")  // error
    ));

    // 2. Deep Navy (Dark)
    m_themes.append(makeTheme(
        QStringLiteral("deep-navy"),
        QStringLiteral("Deep Navy"),
        true,
        QStringLiteral("#243C4C"), // bgPrimary
        QStringLiteral("#1B2E3B"), // bgSecondary
        QStringLiteral("#2B4658"), // bgElevated
        QStringLiteral("#172733"), // bgInput
        QStringLiteral("#E6EEF4"), // textPrimary
        QStringLiteral("#ACBCBF"), // textSecondary
        QStringLiteral("#6E8898"), // textMuted
        QStringLiteral("#5289AD"), // accent
        QStringLiteral("#669EC2"), // accentHover
        QStringLiteral("#F4FCFB"), // accentText
        QStringLiteral("#3C5A6E"), // border
        QStringLiteral("#5289AD"), // borderFocus
        QStringLiteral("#4ADE80"), // success
        QStringLiteral("#FBBF24"), // warning
        QStringLiteral("#F87171")  // error
    ));

    // 3. Catppuccin Mocha (Dark)
    m_themes.append(makeTheme(
        QStringLiteral("catppuccin-mocha"),
        QStringLiteral("Catppuccin Mocha"),
        true,
        QStringLiteral("#1E1E2E"), // bgPrimary (Base)
        QStringLiteral("#181825"), // bgSecondary (Mantle)
        QStringLiteral("#313244"), // bgElevated (Surface0)
        QStringLiteral("#11111B"), // bgInput (Crust)
        QStringLiteral("#CDD6F4"), // textPrimary (Text)
        QStringLiteral("#BAC2DE"), // textSecondary (Subtext1)
        QStringLiteral("#6C7086"), // textMuted (Overlay0)
        QStringLiteral("#CBA6F7"), // accent (Mauve)
        QStringLiteral("#89B4FA"), // accentHover (Blue)
        QStringLiteral("#11111B"), // accentText
        QStringLiteral("#45475A"), // border (Surface1)
        QStringLiteral("#CBA6F7"), // borderFocus
        QStringLiteral("#A6E3A1"), // success (Green)
        QStringLiteral("#F9E2AF"), // warning (Yellow)
        QStringLiteral("#F38BA8")  // error (Red)
    ));

    // 4. Catppuccin Latte (Light)
    m_themes.append(makeTheme(
        QStringLiteral("catppuccin-latte"),
        QStringLiteral("Catppuccin Latte"),
        false,
        QStringLiteral("#EFF1F5"), // bgPrimary (Base)
        QStringLiteral("#E6E9EF"), // bgSecondary (Mantle)
        QStringLiteral("#CCD0DA"), // bgElevated (Surface0)
        QStringLiteral("#FFFFFF"), // bgInput
        QStringLiteral("#4C4F69"), // textPrimary (Text)
        QStringLiteral("#5C5F77"), // textSecondary (Subtext1)
        QStringLiteral("#8C8FA1"), // textMuted (Overlay1)
        QStringLiteral("#8839EF"), // accent (Mauve)
        QStringLiteral("#1E66F5"), // accentHover (Blue)
        QStringLiteral("#EFF1F5"), // accentText
        QStringLiteral("#BCC0CC"), // border (Surface1)
        QStringLiteral("#8839EF"), // borderFocus
        QStringLiteral("#40A02B"), // success (Green)
        QStringLiteral("#DF8E1D"), // warning (Yellow)
        QStringLiteral("#D20F39")  // error (Red)
    ));

    // 5. Nord (Dark)
    m_themes.append(makeTheme(
        QStringLiteral("nord"),
        QStringLiteral("Nord"),
        true,
        QStringLiteral("#2E3440"), // bgPrimary (nord0)
        QStringLiteral("#3B4252"), // bgSecondary (nord1)
        QStringLiteral("#434C5E"), // bgElevated (nord2)
        QStringLiteral("#272C36"), // bgInput
        QStringLiteral("#ECEFF4"), // textPrimary (nord6)
        QStringLiteral("#D8DEE9"), // textSecondary (nord4)
        QStringLiteral("#7B88A1"), // textMuted
        QStringLiteral("#88C0D0"), // accent (nord8)
        QStringLiteral("#81A1C1"), // accentHover (nord9)
        QStringLiteral("#2E3440"), // accentText
        QStringLiteral("#4C566A"), // border (nord3)
        QStringLiteral("#88C0D0"), // borderFocus
        QStringLiteral("#A3BE8C"), // success (nord14)
        QStringLiteral("#EBCB8B"), // warning (nord13)
        QStringLiteral("#BF616A")  // error (nord11)
    ));

    // 6. Gruvbox Dark (Dark)
    m_themes.append(makeTheme(
        QStringLiteral("gruvbox-dark"),
        QStringLiteral("Gruvbox Dark"),
        true,
        QStringLiteral("#282828"), // bgPrimary
        QStringLiteral("#3C3836"), // bgSecondary
        QStringLiteral("#504945"), // bgElevated
        QStringLiteral("#1D2021"), // bgInput
        QStringLiteral("#EBDBB2"), // textPrimary
        QStringLiteral("#D5C4A1"), // textSecondary
        QStringLiteral("#928374"), // textMuted
        QStringLiteral("#D79921"), // accent (Gold)
        QStringLiteral("#FE8019"), // accentHover (Orange)
        QStringLiteral("#1D2021"), // accentText
        QStringLiteral("#665C54"), // border
        QStringLiteral("#FE8019"), // borderFocus
        QStringLiteral("#B8BB26"), // success
        QStringLiteral("#FABD2F"), // warning
        QStringLiteral("#FB4934")  // error
    ));

    // 7. Gruvbox Light (Light)
    m_themes.append(makeTheme(
        QStringLiteral("gruvbox-light"),
        QStringLiteral("Gruvbox Light"),
        false,
        QStringLiteral("#FBF1C7"), // bgPrimary
        QStringLiteral("#EBDBB2"), // bgSecondary
        QStringLiteral("#D5C4A1"), // bgElevated
        QStringLiteral("#F9F5D7"), // bgInput
        QStringLiteral("#3C3836"), // textPrimary
        QStringLiteral("#504945"), // textSecondary
        QStringLiteral("#7C6F64"), // textMuted
        QStringLiteral("#B57614"), // accent (Gold)
        QStringLiteral("#AF3A03"), // accentHover (Orange)
        QStringLiteral("#FBF1C7"), // accentText
        QStringLiteral("#BDAE93"), // border
        QStringLiteral("#AF3A03"), // borderFocus
        QStringLiteral("#79740E"), // success
        QStringLiteral("#B57614"), // warning
        QStringLiteral("#9D0006")  // error
    ));

    // 8. Tokyo Night (Dark)
    m_themes.append(makeTheme(
        QStringLiteral("tokyo-night"),
        QStringLiteral("Tokyo Night"),
        true,
        QStringLiteral("#1A1B26"), // bgPrimary
        QStringLiteral("#24283B"), // bgSecondary
        QStringLiteral("#2F354D"), // bgElevated
        QStringLiteral("#16161E"), // bgInput
        QStringLiteral("#C0CAF5"), // textPrimary
        QStringLiteral("#A9B1D6"), // textSecondary
        QStringLiteral("#565F89"), // textMuted
        QStringLiteral("#7AA2F7"), // accent (Blue)
        QStringLiteral("#BB9AF7"), // accentHover (Purple)
        QStringLiteral("#16161E"), // accentText
        QStringLiteral("#3B4261"), // border
        QStringLiteral("#7AA2F7"), // borderFocus
        QStringLiteral("#9ECE6A"), // success
        QStringLiteral("#E0AF68"), // warning
        QStringLiteral("#F7768E")  // error
    ));

    // 9. Dracula (Dark)
    m_themes.append(makeTheme(
        QStringLiteral("dracula"),
        QStringLiteral("Dracula"),
        true,
        QStringLiteral("#282A36"), // bgPrimary
        QStringLiteral("#343746"), // bgSecondary
        QStringLiteral("#44475A"), // bgElevated
        QStringLiteral("#21222C"), // bgInput
        QStringLiteral("#F8F8F2"), // textPrimary
        QStringLiteral("#BFBFBF"), // textSecondary
        QStringLiteral("#6272A4"), // textMuted
        QStringLiteral("#BD93F9"), // accent (Purple)
        QStringLiteral("#FF79C6"), // accentHover (Pink)
        QStringLiteral("#21222C"), // accentText
        QStringLiteral("#44475A"), // border
        QStringLiteral("#BD93F9"), // borderFocus
        QStringLiteral("#50FA7B"), // success
        QStringLiteral("#F1FA8C"), // warning
        QStringLiteral("#FF5555")  // error
    ));

    // 10. Solarized Dark (Dark)
    m_themes.append(makeTheme(
        QStringLiteral("solarized-dark"),
        QStringLiteral("Solarized Dark"),
        true,
        QStringLiteral("#002B36"), // bgPrimary (base03)
        QStringLiteral("#073642"), // bgSecondary (base02)
        QStringLiteral("#0D4655"), // bgElevated
        QStringLiteral("#00212B"), // bgInput
        QStringLiteral("#FDF6E3"), // textPrimary (base3)
        QStringLiteral("#93A1A1"), // textSecondary (base1)
        QStringLiteral("#586E75"), // textMuted (base01)
        QStringLiteral("#268BD2"), // accent (Blue)
        QStringLiteral("#B58900"), // accentHover (Yellow)
        QStringLiteral("#FDF6E3"), // accentText
        QStringLiteral("#184E5C"), // border
        QStringLiteral("#268BD2"), // borderFocus
        QStringLiteral("#859900"), // success
        QStringLiteral("#B58900"), // warning
        QStringLiteral("#DC322F")  // error
    ));

    // 11. Solarized Light (Light)
    m_themes.append(makeTheme(
        QStringLiteral("solarized-light"),
        QStringLiteral("Solarized Light"),
        false,
        QStringLiteral("#FDF6E3"), // bgPrimary (base3)
        QStringLiteral("#EEE8D5"), // bgSecondary (base2)
        QStringLiteral("#E2DAC2"), // bgElevated
        QStringLiteral("#FFFDF5"), // bgInput
        QStringLiteral("#073642"), // textPrimary (base02)
        QStringLiteral("#586E75"), // textSecondary (base01)
        QStringLiteral("#93A1A1"), // textMuted (base1)
        QStringLiteral("#268BD2"), // accent (Blue)
        QStringLiteral("#CB4B16"), // accentHover (Orange)
        QStringLiteral("#FDF6E3"), // accentText
        QStringLiteral("#D3CBB3"), // border
        QStringLiteral("#268BD2"), // borderFocus
        QStringLiteral("#859900"), // success
        QStringLiteral("#B58900"), // warning
        QStringLiteral("#DC322F")  // error
    ));

    // 12. OLED Pitch Black (Dark)
    m_themes.append(makeTheme(
        QStringLiteral("oled-black"),
        QStringLiteral("OLED Pitch Black"),
        true,
        QStringLiteral("#000000"), // bgPrimary
        QStringLiteral("#121212"), // bgSecondary
        QStringLiteral("#1E1E1E"), // bgElevated
        QStringLiteral("#0A0A0A"), // bgInput
        QStringLiteral("#F8FAFC"), // textPrimary
        QStringLiteral("#CBD5E1"), // textSecondary
        QStringLiteral("#64748B"), // textMuted
        QStringLiteral("#38BDF8"), // accent (Cyan)
        QStringLiteral("#0EA5E9"), // accentHover
        QStringLiteral("#000000"), // accentText
        QStringLiteral("#262626"), // border
        QStringLiteral("#38BDF8"), // borderFocus
        QStringLiteral("#22C55E"), // success
        QStringLiteral("#EAB308"), // warning
        QStringLiteral("#EF4444")  // error
    ));
}

void ThemeManager::loadCustomThemes()
{
    const QString dirPath = customThemesDir();
    QDir dir(dirPath);
    if (!dir.exists()) {
        return;
    }
    const QFileInfoList files = dir.entryInfoList({QStringLiteral("*.json")}, QDir::Files | QDir::Readable, QDir::Name);
    for (const QFileInfo& fi : files) {
        QFile file(fi.absoluteFilePath());
        if (!file.open(QIODevice::ReadOnly)) {
            continue;
        }
        const QJsonDocument doc = QJsonDocument::fromJson(file.readAll());
        if (!doc.isObject()) {
            continue;
        }
        const QJsonObject o = doc.object();
        const QString id = o.value(QStringLiteral("id")).toString().trimmed();
        const QString name = o.value(QStringLiteral("name")).toString().trimmed();
        if (id.isEmpty() || name.isEmpty()) {
            continue;
        }
        const bool isDark = o.value(QStringLiteral("isDark")).toBool(true);
        const ThemeDefinition fallback = isDark ? themeById(QStringLiteral("deep-navy"))
                                                : themeById(QStringLiteral("warm-parchment"));
        ThemeDefinition t = makeTheme(
            id,
            name,
            isDark,
            readToken(o, QStringLiteral("bgPrimary"), fallback.bgPrimary),
            readToken(o, QStringLiteral("bgSecondary"), fallback.bgSecondary),
            readToken(o, QStringLiteral("bgElevated"), fallback.bgElevated),
            readToken(o, QStringLiteral("bgInput"), fallback.bgInput),
            readToken(o, QStringLiteral("textPrimary"), fallback.textPrimary),
            readToken(o, QStringLiteral("textSecondary"), fallback.textSecondary),
            readToken(o, QStringLiteral("textMuted"), fallback.textMuted),
            readToken(o, QStringLiteral("accent"), fallback.accent),
            readToken(o, QStringLiteral("accentHover"), fallback.accentHover),
            readToken(o, QStringLiteral("accentText"), fallback.accentText),
            readToken(o, QStringLiteral("border"), fallback.border),
            readToken(o, QStringLiteral("borderFocus"), fallback.borderFocus),
            readToken(o, QStringLiteral("success"), fallback.success),
            readToken(o, QStringLiteral("warning"), fallback.warning),
            readToken(o, QStringLiteral("error"), fallback.error));

        bool replaced = false;
        for (ThemeDefinition& existing : m_themes) {
            if (existing.id == t.id) {
                existing = t;
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            m_themes.append(t);
        }
    }
}

ThemeDefinition ThemeManager::themeById(const QString& id) const
{
    const QString norm = normalizeThemeId(id);
    for (const ThemeDefinition& t : m_themes) {
        if (t.id == norm) {
            return t;
        }
    }
    return m_themes.isEmpty() ? ThemeDefinition() : m_themes.first();
}

void ThemeManager::restoreSavedTheme(const QString& fallbackId)
{
    QSettings settings;
    QString saved = settings.value(kSettingsKey).toString().trimmed();
    if (saved.isEmpty()) {
        saved = fallbackId;
    }
    applyTheme(saved, false);
}

bool ThemeManager::applyTheme(const QString& id, bool persist)
{
    const ThemeDefinition target = themeById(id);
    if (!target.isValid()) {
        return false;
    }

    m_current = target;
    if (qApp) {
        qApp->setPalette(buildPalette(target));
        qApp->setStyleSheet(compileStylesheet(target));
    }

    if (persist) {
        QSettings settings;
        settings.setValue(kSettingsKey, target.id);
        settings.sync();
    }

    // Keep ConfigManager synchronized without re-entering applyTheme.
    ConfigManager& cfg = ConfigManager::instance();
    if (normalizeThemeId(cfg.theme()) != target.id) {
        cfg.setTheme(target.id);
    }

    emit themeChanged(target);
    return true;
}

void ThemeManager::cycleTheme()
{
    if (m_themes.isEmpty()) {
        return;
    }
    int idx = 0;
    for (int i = 0; i < m_themes.size(); ++i) {
        if (m_themes.at(i).id == m_current.id) {
            idx = (i + 1) % m_themes.size();
            break;
        }
    }
    applyTheme(m_themes.at(idx).id, true);
}

QIcon ThemeManager::createSwatchIcon(const ThemeDefinition& theme, int width, int height)
{
    QPixmap pm(width, height);
    pm.fill(Qt::transparent);

    QPainter p(&pm);
    p.setRenderHint(QPainter::Antialiasing);

    const QRectF r(0.5, 0.5, width - 1.0, height - 1.0);
    p.setPen(QColor(theme.border));
    p.setBrush(QColor(theme.bgPrimary));
    p.drawRoundedRect(r, 3.0, 3.0);

    const double innerW = (width - 4.0) / 3.0;
    const double innerH = height - 4.0;
    p.setPen(Qt::NoPen);
    p.setBrush(QColor(theme.bgSecondary));
    p.drawRect(QRectF(2.0, 2.0, innerW, innerH));
    p.setBrush(QColor(theme.accent));
    p.drawRect(QRectF(2.0 + innerW, 2.0, innerW, innerH));
    p.setBrush(QColor(theme.textPrimary));
    p.drawRect(QRectF(2.0 + 2.0 * innerW, 2.0, innerW, innerH));

    return QIcon(pm);
}

QPalette ThemeManager::buildPalette(const ThemeDefinition& t) const
{
    QPalette pal;
    const QColor bgPrimary(t.bgPrimary);
    const QColor bgSecondary(t.bgSecondary);
    const QColor bgInput(t.bgInput);
    const QColor textPrimary(t.textPrimary);
    const QColor textMuted(t.textMuted);
    const QColor accent(t.accent);
    const QColor accentText(t.accentText);

    pal.setColor(QPalette::Window, bgPrimary);
    pal.setColor(QPalette::WindowText, textPrimary);
    pal.setColor(QPalette::Base, bgInput);
    pal.setColor(QPalette::AlternateBase, bgSecondary);
    pal.setColor(QPalette::ToolTipBase, bgSecondary);
    pal.setColor(QPalette::ToolTipText, textPrimary);
    pal.setColor(QPalette::Text, textPrimary);
    pal.setColor(QPalette::Button, bgSecondary);
    pal.setColor(QPalette::ButtonText, textPrimary);
    pal.setColor(QPalette::BrightText, accentText);
    pal.setColor(QPalette::Highlight, accent);
    pal.setColor(QPalette::HighlightedText, accentText);
    pal.setColor(QPalette::Link, accent);
    pal.setColor(QPalette::PlaceholderText, textMuted);

    pal.setColor(QPalette::Disabled, QPalette::Text, textMuted);
    pal.setColor(QPalette::Disabled, QPalette::WindowText, textMuted);
    pal.setColor(QPalette::Disabled, QPalette::ButtonText, textMuted);
    return pal;
}

QString ThemeManager::compileStylesheet(const ThemeDefinition& t) const
{
    QString qss = QStringLiteral(R"QSS(
/* audcalc tokenized theme: {{NAME}} */
QWidget {
    background-color: {{BG_PRIMARY}};
    color: {{TEXT_PRIMARY}};
    font-size: 13px;
}

QMainWindow, QDialog {
    background-color: {{BG_PRIMARY}};
}

QLabel {
    background: transparent;
    color: {{TEXT_PRIMARY}};
}

QToolTip {
    background-color: {{BG_ELEVATED}};
    color: {{TEXT_PRIMARY}};
    border: 1px solid {{ACCENT}};
    border-radius: 4px;
    padding: 4px 6px;
}

/* Typography helpers */
QLabel#brand {
    font-size: 26px;
    font-weight: 700;
    padding: 4px 6px 12px 6px;
    color: {{TEXT_PRIMARY}};
}
QLabel#pageTitle {
    font-size: 20px;
    font-weight: 700;
    color: {{TEXT_PRIMARY}};
}
QLabel#sectionLabel {
    font-size: 14px;
    font-weight: 700;
    padding-top: 10px;
    color: {{ACCENT}};
}
QLabel#statusLabel, QLabel#trackSubtitle, QLabel#sourceInfo {
    color: {{TEXT_SECONDARY}};
}
QLabel#trackTitle {
    font-size: 14px;
    font-weight: 700;
    color: {{TEXT_PRIMARY}};
}
QLabel#nowTitle {
    font-size: 24px;
    font-weight: 700;
    color: {{TEXT_PRIMARY}};
}
QLabel#nowArtist {
    font-size: 16px;
    color: {{TEXT_SECONDARY}};
}
QLabel#cover, QLabel#bigCover {
    background-color: {{BG_SECONDARY}};
    border: 1px solid {{BORDER}};
    border-radius: 8px;
    font-size: 28px;
    color: {{ACCENT}};
}

/* Sidebar */
QWidget#sidebarWrap {
    background-color: {{BG_SECONDARY}};
    border-right: 1px solid {{BORDER}};
}
QWidget#sidebarWrap QLabel, QWidget#sidebarWrap QListWidget {
    background-color: transparent;
}
QListWidget#sidebar {
    border: none;
    outline: none;
}
QListWidget#sidebar::item {
    padding: 10px 12px;
    border-radius: 8px;
    margin: 2px 0;
    color: {{TEXT_SECONDARY}};
}
QListWidget#sidebar::item:hover:!selected {
    background-color: {{BG_ELEVATED}};
    color: {{TEXT_PRIMARY}};
}
QListWidget#sidebar::item:selected {
    background-color: {{ACCENT}};
    color: {{ACCENT_TEXT}};
}

/* Panels */
QWidget#queuePanel {
    background-color: {{BG_SECONDARY}};
    border-left: 1px solid {{BORDER}};
}
QWidget#playerBar {
    background-color: {{BG_SECONDARY}};
    border-top: 1px solid {{BORDER}};
}
QWidget#queuePanel QLabel, QWidget#playerBar QLabel {
    background-color: transparent;
}

/* Inputs */
QLineEdit, QComboBox, QSpinBox, QTextBrowser, QPlainTextEdit {
    background-color: {{BG_INPUT}};
    color: {{TEXT_PRIMARY}};
    border: 1px solid {{BORDER}};
    border-radius: 8px;
    padding: 6px 10px;
    selection-background-color: {{ACCENT}};
    selection-color: {{ACCENT_TEXT}};
}
QLineEdit:focus, QComboBox:focus, QSpinBox:focus, QTextBrowser:focus {
    border: 1px solid {{BORDER_FOCUS}};
}
QComboBox::drop-down {
    border: none;
    width: 22px;
}
QComboBox QAbstractItemView {
    background-color: {{BG_ELEVATED}};
    color: {{TEXT_PRIMARY}};
    selection-background-color: {{ACCENT}};
    selection-color: {{ACCENT_TEXT}};
    border: 1px solid {{BORDER}};
    outline: none;
}

/* Buttons */
QPushButton, QToolButton {
    background-color: {{BG_ELEVATED}};
    color: {{TEXT_PRIMARY}};
    border: 1px solid {{BORDER}};
    border-radius: 8px;
    padding: 6px 14px;
}
QPushButton:hover, QToolButton:hover {
    background-color: {{BG_SECONDARY}};
    border-color: {{ACCENT_HOVER}};
}
QPushButton:pressed, QToolButton:pressed {
    background-color: {{BG_INPUT}};
}
QPushButton:disabled, QToolButton:disabled {
    color: {{TEXT_MUTED}};
    border-color: {{BORDER}};
}
QPushButton#primaryButton,
QPushButton#modeButton:checked,
QPushButton[chip="true"]:checked,
QPushButton:checked {
    background-color: {{ACCENT}};
    color: {{ACCENT_TEXT}};
    border-color: {{ACCENT}};
}
QPushButton#primaryButton:hover,
QPushButton[chip="true"]:checked:hover,
QPushButton:checked:hover {
    background-color: {{ACCENT_HOVER}};
    border-color: {{ACCENT_HOVER}};
    color: {{ACCENT_TEXT}};
}
QPushButton[chip="true"] {
    border-radius: 14px;
    padding: 4px 16px;
}
QToolButton {
    padding: 4px 8px;
}
QToolButton#playButton {
    border-radius: 22px;
    padding: 8px;
    border-color: transparent;
    background-color: transparent;
}
QToolButton#playButton:hover {
    background-color: {{BG_ELEVATED}};
}

/* Checkboxes & RadioButtons */
QCheckBox, QRadioButton {
    background: transparent;
    color: {{TEXT_PRIMARY}};
    spacing: 6px;
}
QCheckBox::indicator, QRadioButton::indicator {
    width: 16px;
    height: 16px;
    border: 1px solid {{BORDER}};
    border-radius: 4px;
    background-color: {{BG_INPUT}};
}
QCheckBox::indicator:checked, QRadioButton::indicator:checked {
    background-color: {{ACCENT}};
    border-color: {{ACCENT}};
}

/* Tabs */
QTabWidget::pane {
    border: 1px solid {{BORDER}};
    border-radius: 8px;
    background-color: {{BG_PRIMARY}};
    top: -1px;
}
QTabBar::tab {
    background-color: {{BG_SECONDARY}};
    color: {{TEXT_SECONDARY}};
    border: 1px solid {{BORDER}};
    border-bottom: none;
    border-top-left-radius: 6px;
    border-top-right-radius: 6px;
    padding: 6px 14px;
    margin-right: 2px;
}
QTabBar::tab:selected {
    background-color: {{BG_PRIMARY}};
    color: {{TEXT_PRIMARY}};
    border-bottom: 2px solid {{ACCENT}};
}
QTabBar::tab:hover:!selected {
    background-color: {{BG_ELEVATED}};
}

/* Lists, trees, and tables */
QTreeWidget, QListWidget, QTableWidget, QTableView {
    background-color: {{BG_SECONDARY}};
    alternate-background-color: {{BG_PRIMARY}};
    color: {{TEXT_PRIMARY}};
    border: 1px solid {{BORDER}};
    border-radius: 8px;
    selection-background-color: {{ACCENT}};
    selection-color: {{ACCENT_TEXT}};
    outline: none;
}
QTreeWidget::item, QListWidget::item, QTableWidget::item {
    padding: 5px 4px;
}
QTreeWidget::item:hover:!selected, QListWidget::item:hover:!selected {
    background-color: {{BG_ELEVATED}};
}
QHeaderView::section {
    background-color: {{BG_SECONDARY}};
    color: {{TEXT_SECONDARY}};
    border: none;
    border-bottom: 1px solid {{BORDER}};
    padding: 6px 8px;
    font-weight: 600;
}

/* Sliders */
QSlider::groove:horizontal {
    height: 4px;
    background: {{BORDER}};
    border-radius: 2px;
}
QSlider::sub-page:horizontal {
    background: {{ACCENT}};
    border-radius: 2px;
}
QSlider::handle:horizontal {
    background: {{TEXT_PRIMARY}};
    border: 1px solid {{ACCENT}};
    width: 14px;
    height: 14px;
    margin: -5px 0;
    border-radius: 7px;
}
QSlider::handle:horizontal:hover {
    background: {{ACCENT_HOVER}};
}

/* Scroll bars */
QScrollBar:vertical {
    background: transparent;
    width: 12px;
    margin: 0;
}
QScrollBar::handle:vertical {
    background: {{BORDER}};
    border-radius: 5px;
    min-height: 28px;
    margin: 2px;
}
QScrollBar::handle:vertical:hover {
    background: {{ACCENT}};
}
QScrollBar::add-line:vertical, QScrollBar::sub-line:vertical {
    height: 0;
}
QScrollBar:horizontal {
    background: transparent;
    height: 12px;
    margin: 0;
}
QScrollBar::handle:horizontal {
    background: {{BORDER}};
    border-radius: 5px;
    min-width: 28px;
    margin: 2px;
}
QScrollBar::handle:horizontal:hover {
    background: {{ACCENT}};
}
QScrollBar::add-line:horizontal, QScrollBar::sub-line:horizontal {
    width: 0;
}

/* Progress, status bar, menus */
QProgressBar {
    background-color: {{BG_SECONDARY}};
    color: {{TEXT_PRIMARY}};
    border: 1px solid {{BORDER}};
    border-radius: 6px;
    text-align: center;
}
QProgressBar::chunk {
    background-color: {{ACCENT}};
    border-radius: 5px;
}
QStatusBar {
    background-color: {{BG_SECONDARY}};
    border-top: 1px solid {{BORDER}};
    color: {{TEXT_SECONDARY}};
}
QStatusBar QLabel {
    background: transparent;
    color: {{TEXT_SECONDARY}};
}
QMenu {
    background-color: {{BG_ELEVATED}};
    color: {{TEXT_PRIMARY}};
    border: 1px solid {{BORDER}};
    padding: 4px;
}
QMenu::item {
    padding: 6px 22px;
    border-radius: 4px;
}
QMenu::item:selected {
    background-color: {{ACCENT}};
    color: {{ACCENT_TEXT}};
}
QDialogButtonBox QPushButton {
    min-width: 80px;
}

/* Top bar, notices */
QWidget#topBar {
    background-color: {{BG_PRIMARY}};
    border-bottom: 1px solid {{BORDER}};
}
QPushButton#languageButton {
    padding: 4px 16px;
    font-weight: 600;
}
QComboBox#themeQuickCombo {
    padding: 4px 10px;
    min-width: 210px;
}
QFrame#noticeBanner {
    background-color: {{BG_SECONDARY}};
    border-bottom: 1px solid {{ACCENT}};
}
QFrame#noticeBanner QLabel {
    background: transparent;
}
QLabel#noticeText {
    font-size: 15px;
    font-weight: 700;
    color: {{TEXT_PRIMARY}};
}
QLabel#noticeStatus {
    font-weight: 700;
    padding: 0 10px;
    color: {{TEXT_SECONDARY}};
}
QToolButton#downloadButton {
    background-color: {{BG_ELEVATED}};
    border: 1px solid {{BORDER}};
    border-radius: 8px;
    padding: 5px 24px 5px 12px;
    font-weight: 600;
}
QToolButton#downloadButton:hover {
    background-color: {{BG_SECONDARY}};
    border-color: {{ACCENT_HOVER}};
}
QToolButton#downloadButton::menu-button {
    border: none;
    width: 18px;
}
)QSS");

    qss.replace(QStringLiteral("{{NAME}}"), t.name);
    qss.replace(QStringLiteral("{{BG_PRIMARY}}"), t.bgPrimary);
    qss.replace(QStringLiteral("{{BG_SECONDARY}}"), t.bgSecondary);
    qss.replace(QStringLiteral("{{BG_ELEVATED}}"), t.bgElevated);
    qss.replace(QStringLiteral("{{BG_INPUT}}"), t.bgInput);
    qss.replace(QStringLiteral("{{TEXT_PRIMARY}}"), t.textPrimary);
    qss.replace(QStringLiteral("{{TEXT_SECONDARY}}"), t.textSecondary);
    qss.replace(QStringLiteral("{{TEXT_MUTED}}"), t.textMuted);
    qss.replace(QStringLiteral("{{ACCENT}}"), t.accent);
    qss.replace(QStringLiteral("{{ACCENT_HOVER}}"), t.accentHover);
    qss.replace(QStringLiteral("{{ACCENT_TEXT}}"), t.accentText);
    qss.replace(QStringLiteral("{{BORDER}}"), t.border);
    qss.replace(QStringLiteral("{{BORDER_FOCUS}}"), t.borderFocus);
    qss.replace(QStringLiteral("{{SUCCESS}}"), t.success);
    qss.replace(QStringLiteral("{{WARNING}}"), t.warning);
    qss.replace(QStringLiteral("{{ERROR}}"), t.error);
    return qss;
}

} // namespace audcalc
