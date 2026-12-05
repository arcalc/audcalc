#include "core/UpdateChecker.hpp"

#include <QCoreApplication>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QProcess>
#include <QStandardPaths>
#include <QVersionNumber>

#include <memory>

namespace audcalc {

namespace {

constexpr const char* kReleaseApi = "https://api.github.com/repos/arcalc/audcalc/releases/latest";
constexpr const char* kVersionRaw = "https://raw.githubusercontent.com/arcalc/audcalc/main/VERSION";

QNetworkRequest makeRequest(const char* url)
{
    QNetworkRequest request{QUrl(QString::fromLatin1(url))};
    request.setHeader(QNetworkRequest::UserAgentHeader, QStringLiteral("audcalc/") + QCoreApplication::applicationVersion());
    request.setRawHeader(QByteArrayLiteral("Accept"), QByteArrayLiteral("application/vnd.github+json"));
    request.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
    return request;
}

QString stripV(QString tag)
{
    tag = tag.trimmed();
    if (tag.startsWith(QLatin1Char('v')) || tag.startsWith(QLatin1Char('V'))) {
        tag.remove(0, 1);
    }
    return tag;
}

} // namespace

UpdateChecker::UpdateChecker(QObject* parent)
    : QObject(parent)
{
}

QString UpdateChecker::currentVersion()
{
    return QCoreApplication::applicationVersion();
}

void UpdateChecker::check()
{
    auto result = std::make_shared<Result>();
    result->current = currentVersion();
    auto pending = std::make_shared<int>(2);
    auto errors = std::make_shared<QStringList>();

    const auto done = [this, result, pending, errors]() {
        if (--*pending > 0) {
            return;
        }
        const QString candidate = result->hasRelease ? stripV(result->latestTag) : result->mainVersion;
        const QVersionNumber latest = QVersionNumber::fromString(candidate);
        const QVersionNumber current = QVersionNumber::fromString(result->current);
        result->updateAvailable = !latest.isNull() && latest > current;
        if (!result->hasRelease && result->mainVersion.isEmpty()) {
            result->error = errors->join(QStringLiteral(" "));
        }
        emit finished(*result);
    };

    QNetworkReply* release = m_nam.get(makeRequest(kReleaseApi));
    connect(release, &QNetworkReply::finished, this, [release, result, errors, done]() {
        release->deleteLater();
        const int status = release->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
        if (release->error() == QNetworkReply::NoError) {
            const QJsonObject o = QJsonDocument::fromJson(release->readAll()).object();
            result->latestTag = o.value(QLatin1String("tag_name")).toString();
            result->releaseName = o.value(QLatin1String("name")).toString();
            result->notes = o.value(QLatin1String("body")).toString();
            result->releaseUrl = o.value(QLatin1String("html_url")).toString();
            result->hasRelease = !result->latestTag.isEmpty();
        } else if (status != 404) {   // 404 simply means the repository has no release yet
            errors->append(release->errorString());
        }
        done();
    });

    QNetworkReply* version = m_nam.get(makeRequest(kVersionRaw));
    connect(version, &QNetworkReply::finished, this, [version, result, errors, done]() {
        version->deleteLater();
        if (version->error() == QNetworkReply::NoError) {
            result->mainVersion = QString::fromUtf8(version->readAll()).trimmed();
        } else {
            errors->append(version->errorString());
        }
        done();
    });
}

bool UpdateChecker::launchUpdater(QString* error)
{
#if defined(Q_OS_WIN)
    const bool ok = QProcess::startDetached(QStringLiteral("cmd.exe"),
        {QStringLiteral("/c"), QStringLiteral("start"), QString(), QStringLiteral("powershell"),
         QStringLiteral("-NoExit"), QStringLiteral("-NoProfile"), QStringLiteral("-ExecutionPolicy"),
         QStringLiteral("Bypass"), QStringLiteral("-Command"),
         QStringLiteral("irm https://raw.githubusercontent.com/arcalc/audcalc/main/install.ps1 | iex")});
    if (!ok && error) {
        *error = QStringLiteral("Could not start PowerShell. Run: irm https://raw.githubusercontent.com/arcalc/audcalc/main/install.ps1 | iex");
    }
    return ok;
#elif defined(Q_OS_LINUX)
    const QString script = QStringLiteral(
        "curl -fsSL https://raw.githubusercontent.com/arcalc/audcalc/main/install.sh | bash -s -- --update; "
        "echo; read -r -p 'Press Enter to close...' _");
    struct Terminal { const char* exe; const char* flag; };
    static const Terminal terminals[] = {
        {"x-terminal-emulator", "-e"}, {"gnome-terminal", "--"}, {"konsole", "-e"}, {"xfce4-terminal", "-x"},
        {"alacritty", "-e"}, {"kitty", ""}, {"xterm", "-e"},
    };
    for (const Terminal& t : terminals) {
        const QString path = QStandardPaths::findExecutable(QString::fromLatin1(t.exe));
        if (path.isEmpty()) {
            continue;
        }
        QStringList args;
        if (t.flag[0] != '\0') {
            args << QString::fromLatin1(t.flag);
        }
        args << QStringLiteral("bash") << QStringLiteral("-c") << script;
        if (QProcess::startDetached(path, args)) {
            return true;
        }
    }
    if (error) {
        *error = QStringLiteral("No terminal emulator was found. Run this in a terminal:\n") + script;
    }
    return false;
#else
    if (error) {
        *error = QStringLiteral("Automatic updating is not available on this system yet. "
                                "Download the latest version from https://github.com/arcalc/audcalc");
    }
    return false;
#endif
}

} // namespace audcalc
