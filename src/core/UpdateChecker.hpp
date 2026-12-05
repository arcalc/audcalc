#pragma once

#include <QNetworkAccessManager>
#include <QObject>
#include <QString>

namespace audcalc {

// Checks the GitHub repository (latest release and the VERSION file on main) and starts
// the platform updater (install.sh on Linux, install.ps1 on Windows).
class UpdateChecker : public QObject {
    Q_OBJECT

public:
    struct Result {
        QString current;
        QString latestTag;      // latest release tag, empty if there is no release
        QString releaseName;
        QString notes;          // release notes (Markdown)
        QString releaseUrl;
        QString mainVersion;    // contents of VERSION on the main branch
        bool    hasRelease = false;
        bool    updateAvailable = false;
        QString error;
    };

    explicit UpdateChecker(QObject* parent = nullptr);

    static QString currentVersion();
    void check();

    // Opens the updater in a terminal (Linux) or console window (Windows). Returns false and
    // fills `error` (with the command to run by hand) when it cannot.
    static bool launchUpdater(QString* error);

signals:
    void finished(const UpdateChecker::Result& result);

private:
    QNetworkAccessManager m_nam;
};

} // namespace audcalc
