#pragma once

#include <QColor>
#include <QIcon>
#include <QList>
#include <QObject>
#include <QPalette>
#include <QString>

namespace audcalc {

struct ThemeDefinition {
    QString id;
    QString name;
    bool    isDark = false;

    // Surface & background tokens
    QString bgPrimary;
    QString bgSecondary;
    QString bgElevated;
    QString bgInput;

    // Text tokens
    QString textPrimary;
    QString textSecondary;
    QString textMuted;

    // Accent tokens
    QString accent;
    QString accentHover;
    QString accentText;

    // Border tokens
    QString border;
    QString borderFocus;

    // Semantic status tokens
    QString success;
    QString warning;
    QString error;

    bool isValid() const { return !id.isEmpty() && !name.isEmpty() && !bgPrimary.isEmpty(); }
};

class ThemeManager : public QObject {
    Q_OBJECT

public:
    static ThemeManager& instance();

    QList<ThemeDefinition> themes() const { return m_themes; }
    ThemeDefinition themeById(const QString& id) const;
    ThemeDefinition currentTheme() const { return m_current; }
    QString currentThemeId() const { return m_current.id; }

    // Normalizes legacy IDs ("light" -> "warm-parchment", "dark" -> "deep-navy").
    static QString normalizeThemeId(const QString& id);

    // Directory where user-supplied .json themes are stored.
    static QString customThemesDir();

    // Reloads built-in + custom .json themes from customThemesDir().
    void reloadThemes();

    // Restores persisted theme from QSettings (or fallbackId if none saved).
    void restoreSavedTheme(const QString& fallbackId = QStringLiteral("warm-parchment"));

    // Applies the theme immediately at runtime (QSS + QPalette) and persists to QSettings.
    bool applyTheme(const QString& id, bool persist = true);

    // Cycles to the next theme in the list.
    void cycleTheme();

    // Builds a compact multi-color preview swatch icon for menus, combos, and Settings.
    static QIcon createSwatchIcon(const ThemeDefinition& theme, int width = 36, int height = 16);

signals:
    void themeChanged(const audcalc::ThemeDefinition& theme);
    void themesReloaded();

private:
    explicit ThemeManager(QObject* parent = nullptr);
    ~ThemeManager() override = default;

    void loadBuiltInThemes();
    void loadCustomThemes();
    QString compileStylesheet(const ThemeDefinition& t) const;
    QPalette buildPalette(const ThemeDefinition& t) const;

    QList<ThemeDefinition> m_themes;
    ThemeDefinition        m_current;
};

} // namespace audcalc
