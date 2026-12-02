#include "ui/DownloadButton.hpp"

#include <QAction>
#include <QMenu>
#include <QTimer>

#include "core/ConfigManager.hpp"
#include "core/DownloadFormats.hpp"
#include "core/Translator.hpp"

namespace audcalc {

DownloadButton::DownloadButton(const char* english, QWidget* parent)
    : QToolButton(parent)
    , m_english(english)
{
    setObjectName(QStringLiteral("downloadButton"));
    setPopupMode(QToolButton::MenuButtonPopup);
    setCursor(Qt::PointingHandCursor);
    m_menu = new QMenu(this);
    setMenu(m_menu);

    connect(this, &QToolButton::clicked, this, [this]() {
        emit formatChosen(ConfigManager::instance().downloadFormat());
    });
    connect(&Translator::instance(), &Translator::languageChanged, this, [this]() { rebuild(); });
    rebuild();
}

void DownloadButton::rebuild()
{
    m_menu->clear();
    for (const DownloadFormat& f : downloadFormats()) {
        QAction* action = m_menu->addAction(i18n(f.label));
        const QString key = f.key;
        connect(action, &QAction::triggered, this, [this, key]() { emit formatChosen(key); });
    }
    setToolTip(i18n("Download using the default format, or open the menu to pick a format"));
    setText(m_queued ? i18n("Queued") + QLatin1Char(' ') + QChar(0x2713) : i18n(m_english));
}

void DownloadButton::showQueued()
{
    m_queued = true;
    rebuild();
    QTimer::singleShot(2500, this, [this]() {
        m_queued = false;
        rebuild();
    });
}

} // namespace audcalc
