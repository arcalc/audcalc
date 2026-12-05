#include <QApplication>
#include <QCommandLineParser>
#include <QFile>
#include <QIcon>
#include <QList>
#include <QSurfaceFormat>

#include <clocale>

#include "core/ConfigManager.hpp"
#include "core/Track.hpp"
#include "core/ToolsManager.hpp"
#include "core/Translator.hpp"
#include "ui/MainWindow.hpp"

#ifndef AUDCALC_VERSION
#define AUDCALC_VERSION "1.0.0"
#endif

namespace {

// Loads :/styles/light.qss or :/styles/dark.qss (see resources/resources.qrc).
void applyTheme(QApplication& app, const QString& theme)
{
    const QString name = (theme == QLatin1String("dark")) ? QStringLiteral("dark") : QStringLiteral("light");
    QFile file(QStringLiteral(":/styles/%1.qss").arg(name));
    if (file.open(QIODevice::ReadOnly | QIODevice::Text)) {
        app.setStyleSheet(QString::fromUtf8(file.readAll()));
    } else {
        qWarning("audcalc: could not load theme '%s'", qPrintable(name));
        app.setStyleSheet(QString());
    }
}

void registerMetaTypes()
{
    qRegisterMetaType<audcalc::Track>("audcalc::Track");
    qRegisterMetaType<audcalc::Album>("audcalc::Album");
    qRegisterMetaType<audcalc::Playlist>("audcalc::Playlist");
    qRegisterMetaType<audcalc::Artist>("audcalc::Artist");
    qRegisterMetaType<audcalc::SearchResults>("audcalc::SearchResults");
    qRegisterMetaType<QList<audcalc::Track>>("QList<audcalc::Track>");
}

} // namespace

int main(int argc, char* argv[])
{
    QCoreApplication::setOrganizationName(QStringLiteral("audcalc"));
    QCoreApplication::setApplicationName(QStringLiteral("audcalc"));
    QCoreApplication::setApplicationVersion(QStringLiteral(AUDCALC_VERSION));
    QGuiApplication::setApplicationDisplayName(QStringLiteral("audcalc"));
    QGuiApplication::setDesktopFileName(QStringLiteral("audcalc"));

    // libmpv's render API needs a desktop OpenGL context.
    QSurfaceFormat format;
    format.setRenderableType(QSurfaceFormat::OpenGL);
    format.setVersion(3, 3);
    format.setProfile(QSurfaceFormat::CoreProfile);
    format.setSwapInterval(1);
    QSurfaceFormat::setDefaultFormat(format);

    QApplication app(argc, argv);

    // libmpv requires the C numeric locale; Qt resets it during startup.
    std::setlocale(LC_NUMERIC, "C");

    QCommandLineParser parser;
    parser.setApplicationDescription(QStringLiteral("Unified YouTube, Spotify and SoundCloud player"));
    parser.addHelpOption();
    parser.addVersionOption();
    parser.process(app);

    audcalc::ToolsManager::applyLocalBinToPath();   // ~/.local/share/audcalc/bin first on PATH
    registerMetaTypes();
    app.setStyle(QStringLiteral("Fusion"));

    audcalc::ConfigManager& config = audcalc::ConfigManager::instance();
    config.load();
    audcalc::Translator::instance().setLanguage(config.language());   // English unless the user chose Arabic

    applyTheme(app, config.theme());
    QObject::connect(&config, &audcalc::ConfigManager::themeChanged, &app,
                     [&app](const QString& theme) { applyTheme(app, theme); });

    audcalc::MainWindow window;
    window.show();

    return app.exec();
}
