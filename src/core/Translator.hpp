#pragma once

#include <QObject>
#include <QString>

class QWidget;

namespace audcalc {

// Built-in English/Arabic translation (no .qm files to go missing). English is the
// default. Switching the language re-translates every widget live and flips the
// application layout direction (Arabic is right-to-left).
class Translator : public QObject {
    Q_OBJECT

public:
    static Translator& instance();

    QString language() const { return m_language; }
    bool isArabic() const { return m_language == QLatin1String("ar"); }

    // "en" or "ar": applies the layout direction, persists the choice and emits languageChanged().
    void setLanguage(const QString& language);

    QString translate(const QString& english) const;

    // Translates the visible texts (labels, buttons, tool tips, placeholders, headers,
    // combo items, menu actions) of a widget tree. Safe to call repeatedly in either direction.
    void retranslate(QWidget* root) const;

signals:
    void languageChanged();

private:
    explicit Translator(QObject* parent = nullptr);
    ~Translator() override = default;

    QString m_language = QStringLiteral("en");
};

inline QString i18n(const char* english) { return Translator::instance().translate(QString::fromUtf8(english)); }
inline QString i18n(const QString& english) { return Translator::instance().translate(english); }

} // namespace audcalc
