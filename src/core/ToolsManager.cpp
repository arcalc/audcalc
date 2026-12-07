#include "core/ToolsManager.hpp"

#include <QCoreApplication>
#include <QDir>
#include <QDirIterator>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QProcess>
#include <QRegularExpression>
#include <QStandardPaths>
#include <QSysInfo>
#include <QTimer>

#include <algorithm>
#include <utility>

#include "core/ConfigManager.hpp"

namespace audcalc {

namespace {

bool isWindows()
{
#ifdef Q_OS_WIN
    return true;
#else
    return false;
#endif
}

bool isMac()
{
#ifdef Q_OS_MACOS
    return true;
#else
    return false;
#endif
}

bool isArm()
{
    const QString arch = QSysInfo::currentCpuArchitecture();
    return arch.contains(QLatin1String("arm"), Qt::CaseInsensitive) || arch.contains(QLatin1String("aarch64"));
}

QString exeName(const QString& base)
{
    return isWindows() ? base + QStringLiteral(".exe") : base;
}

void makeExecutable(const QString& path)
{
    QFile::setPermissions(path, QFileDevice::ReadOwner | QFileDevice::WriteOwner | QFileDevice::ExeOwner
                                    | QFileDevice::ReadGroup | QFileDevice::ExeGroup
                                    | QFileDevice::ReadOther | QFileDevice::ExeOther);
}

QNetworkRequest githubRequest(const QUrl& url)
{
    QNetworkRequest request(url);
    request.setHeader(QNetworkRequest::UserAgentHeader,
                      QStringLiteral("audcalc/") + QCoreApplication::applicationVersion());
    request.setRawHeader(QByteArrayLiteral("Accept"), QByteArrayLiteral("application/vnd.github+json"));
    request.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
    return request;
}

} // namespace

ToolsManager::ToolsManager(QObject* parent)
    : QObject(parent)
{
    m_nam.setRedirectPolicy(QNetworkRequest::NoLessSafeRedirectPolicy);
    m_tools = baseTools();
}

QString ToolsManager::binDir()
{
    return ConfigManager::binDir();
}

void ToolsManager::applyLocalBinToPath()
{
    const QString bin = binDir();
    QDir().mkpath(bin);
    const QString path = qEnvironmentVariable("PATH");
    const QStringList parts = path.split(QDir::listSeparator(), Qt::SkipEmptyParts);
    if (!parts.contains(bin)) {
        qputenv("PATH", (path.isEmpty() ? bin : (path + QDir::listSeparator() + bin)).toLocal8Bit());
    }
}

bool ToolsManager::isArch()
{
#ifdef Q_OS_LINUX
    return QFileInfo::exists(QStringLiteral("/etc/arch-release"));
#else
    return false;
#endif
}

QString ToolsManager::locate(const QString& binary)
{
    const QString sys = QStandardPaths::findExecutable(binary);
    return sys.isEmpty() ? QStandardPaths::findExecutable(binary, {binDir()}) : sys;
}

QList<ToolsManager::Tool> ToolsManager::baseTools() const
{
    QList<Tool> list;
    const auto add = [&list, this](const QString& id, const QString& name, const QString& binary, bool required,
                                   bool recommended, const QString& note) {
        Tool t;
        t.id = id;
        t.name = name;
        t.binary = binary;
        t.required = required;
        t.recommended = recommended;
        Plan plan;
        t.installable = planFor(id, &plan);
        t.note = t.installable ? QString() : note;
        list.append(t);
    };
    add(QStringLiteral("yt-dlp"), QStringLiteral("yt-dlp"), QStringLiteral("yt-dlp"), true, true, QString());
    add(QStringLiteral("ffmpeg"), QStringLiteral("ffmpeg"), QStringLiteral("ffmpeg"), false, true,
        QStringLiteral("Install it with your package manager (for example: brew install ffmpeg)."));
    add(QStringLiteral("ffprobe"), QStringLiteral("ffprobe"), QStringLiteral("ffprobe"), false, true,
        QStringLiteral("Comes with ffmpeg."));
    add(QStringLiteral("jsruntime"), QStringLiteral("JavaScript runtime (deno or node)"), QStringLiteral("deno"),
        false, true, QStringLiteral("Install deno or node with your package manager."));
    add(QStringLiteral("aria2c"), QStringLiteral("aria2c"), QStringLiteral("aria2c"), false, true,
        QStringLiteral("No official standalone build exists for this system: install aria2 with your package manager."));
    add(QStringLiteral("mpv"), QStringLiteral("mpv"), QStringLiteral("mpv"), false, isArch(),
        QStringLiteral("The mpv project publishes source only: install mpv with your package manager."));
    add(QStringLiteral("spotdl"), QStringLiteral("spotDL"), QStringLiteral("spotdl"), false, false,
        QStringLiteral("No standalone spotDL build was found for this system."));
    return list;
}

const ToolsManager::Tool* ToolsManager::tool(const QString& id) const
{
    for (const Tool& t : m_tools) {
        if (t.id == id) {
            return &t;
        }
    }
    return nullptr;
}

QList<ToolsManager::Tool> ToolsManager::missing() const
{
    QList<Tool> out;
    for (const Tool& t : m_tools) {
        if (!t.installed && (t.required || t.recommended)) {
            out.append(t);
        }
    }
    return out;
}

// ---- detection -----------------------------------------------------------------

void ToolsManager::refresh()
{
    const quint64 generation = ++m_generation;
    m_tools = baseTools();
    m_pendingDetect = 0;

    for (int i = 0; i < m_tools.size(); ++i) {
        Tool& t = m_tools[i];
        QString path = locate(t.binary);
        if (path.isEmpty() && t.id == QLatin1String("jsruntime")) {
            path = locate(QStringLiteral("node"));
        }
        if (path.isEmpty()) {
            continue;
        }
        t.installed = true;
        t.path = path;
        t.managed = QFileInfo(path).absolutePath() == QFileInfo(binDir()).absoluteFilePath();

        ++m_pendingDetect;
        auto* proc = new QProcess(this);
        const QString id = t.id;
        const QString versionArg = (t.id == QLatin1String("ffmpeg") || t.id == QLatin1String("ffprobe"))
                                       ? QStringLiteral("-version") : QStringLiteral("--version");
        QTimer::singleShot(8000, proc, [proc]() {
            if (proc->state() != QProcess::NotRunning) {
                proc->kill();
            }
        });
        connect(proc, &QProcess::finished, this, [this, proc, id, generation]() {
            const QString first = QString::fromUtf8(proc->readAllStandardOutput()).section(QLatin1Char('\n'), 0, 0).trimmed();
            proc->deleteLater();
            if (generation != m_generation) {
                return;
            }
            for (Tool& tool : m_tools) {
                if (tool.id == id) {
                    tool.version = first.left(70);
                }
            }
            if (--m_pendingDetect == 0) {
                emit toolsChanged();
            }
        });
        connect(proc, &QProcess::errorOccurred, this, [this, proc, generation](QProcess::ProcessError e) {
            if (e != QProcess::FailedToStart) {
                return;
            }
            proc->deleteLater();
            if (generation == m_generation && --m_pendingDetect == 0) {
                emit toolsChanged();
            }
        });
        proc->start(path, {versionArg});
    }
    if (m_pendingDetect == 0) {
        QTimer::singleShot(0, this, [this]() { emit toolsChanged(); });
    }
}

// ---- install plans -------------------------------------------------------------

bool ToolsManager::planFor(const QString& id, Plan* plan) const
{
    const bool arm = isArm();
    if (id == QLatin1String("yt-dlp")) {
        QString asset;
        if (isWindows()) {
            asset = arm ? QStringLiteral("yt-dlp_arm64.exe") : QStringLiteral("yt-dlp.exe");
        } else if (isMac()) {
            asset = QStringLiteral("yt-dlp_macos");
        } else {
            asset = arm ? QStringLiteral("yt-dlp_linux_aarch64") : QStringLiteral("yt-dlp_linux");
        }
        plan->directUrl = QStringLiteral("https://github.com/yt-dlp/yt-dlp/releases/latest/download/") + asset;
        plan->binaries = {exeName(QStringLiteral("yt-dlp"))};
        plan->archive = false;
        return true;
    }
    if (id == QLatin1String("ffmpeg") || id == QLatin1String("ffprobe")) {
        if (isMac()) {
            return false;
        }
        plan->repo = QStringLiteral("yt-dlp/FFmpeg-Builds");
        if (isWindows()) {
            plan->patterns = {arm ? QStringLiteral("^ffmpeg-master-latest-winarm64-gpl\\.zip$")
                                  : QStringLiteral("^ffmpeg-master-latest-win64-gpl\\.zip$")};
        } else {
            plan->patterns = {arm ? QStringLiteral("^ffmpeg-master-latest-linuxarm64-gpl\\.tar\\.xz$")
                                  : QStringLiteral("^ffmpeg-master-latest-linux64-gpl\\.tar\\.xz$")};
        }
        plan->binaries = {exeName(QStringLiteral("ffmpeg")), exeName(QStringLiteral("ffprobe"))};
        plan->archive = true;
        return true;
    }
    if (id == QLatin1String("aria2c")) {
        if (!isWindows()) {
            return false;   // aria2 publishes Windows binaries only
        }
        plan->repo = QStringLiteral("aria2/aria2");
        plan->patterns = {QStringLiteral("win-64bit.*\\.zip$")};
        plan->binaries = {QStringLiteral("aria2c.exe")};
        plan->archive = true;
        return true;
    }
    if (id == QLatin1String("jsruntime")) {
        plan->repo = QStringLiteral("denoland/deno");
        if (isWindows()) {
            plan->patterns = {QStringLiteral("^deno-x86_64-pc-windows-msvc\\.zip$")};
        } else if (isMac()) {
            plan->patterns = {arm ? QStringLiteral("^deno-aarch64-apple-darwin\\.zip$")
                                  : QStringLiteral("^deno-x86_64-apple-darwin\\.zip$")};
        } else {
            plan->patterns = {arm ? QStringLiteral("^deno-aarch64-unknown-linux-gnu\\.zip$")
                                  : QStringLiteral("^deno-x86_64-unknown-linux-gnu\\.zip$")};
        }
        plan->binaries = {exeName(QStringLiteral("deno"))};
        plan->archive = true;
        return true;
    }
    if (id == QLatin1String("spotdl")) {
        plan->repo = QStringLiteral("spotDL/spotify-downloader");
        if (isWindows()) {
            plan->patterns = {QStringLiteral("win.*\\.exe$")};
        } else if (isMac()) {
            plan->patterns = {arm ? QStringLiteral("(darwin|macos).*arm64") : QStringLiteral("(darwin|macos)")};
        } else {
            plan->patterns = {arm ? QStringLiteral("linux.*(arm|aarch)") : QStringLiteral("linux$")};
        }
        plan->binaries = {exeName(QStringLiteral("spotdl"))};
        plan->archive = false;
        return true;
    }
    return false;
}

// ---- installation ----------------------------------------------------------------

void ToolsManager::install(const QString& id)
{
    installMany({id});
}

void ToolsManager::installMany(const QStringList& ids)
{
    for (const QString& id : ids) {
        // ffprobe ships in the ffmpeg archive: install it once.
        const QString real = id == QLatin1String("ffprobe") ? QStringLiteral("ffmpeg") : id;
        if (!m_queue.contains(real)) {
            m_queue.append(real);
        }
    }
    if (!m_busy) {
        startNext();
    }
}

void ToolsManager::fail(const QString& id, const QString& message)
{
    emit installFinished(id, false, message);
    m_busy = false;
    startNext();
}

void ToolsManager::startNext()
{
    if (m_busy) {
        return;
    }
    if (m_queue.isEmpty()) {
        refresh();
        return;
    }
    const QString id = m_queue.takeFirst();
    Plan plan;
    if (!planFor(id, &plan)) {
        emit installFinished(id, false, QStringLiteral("No official standalone build is available for this system."));
        startNext();
        return;
    }
    m_busy = true;
    QDir().mkpath(binDir());
    emit installProgress(id, 0, QStringLiteral("Starting..."));

    if (!plan.directUrl.isEmpty()) {
        download(id, plan.directUrl, plan);
        return;
    }
    // Ask GitHub for the latest release and pick the matching asset.
    QNetworkReply* reply = m_nam.get(githubRequest(QUrl(QStringLiteral("https://api.github.com/repos/%1/releases/latest").arg(plan.repo))));
    connect(reply, &QNetworkReply::finished, this, [this, reply, id, plan]() {
        reply->deleteLater();
        if (reply->error() != QNetworkReply::NoError) {
            fail(id, QStringLiteral("Could not query GitHub: ") + reply->errorString());
            return;
        }
        const QJsonArray assets = QJsonDocument::fromJson(reply->readAll()).object().value(QLatin1String("assets")).toArray();
        for (const QString& pattern : plan.patterns) {
            const QRegularExpression re(pattern, QRegularExpression::CaseInsensitiveOption);
            for (const QJsonValue& a : assets) {
                const QJsonObject o = a.toObject();
                if (re.match(o.value(QLatin1String("name")).toString()).hasMatch()) {
                    download(id, o.value(QLatin1String("browser_download_url")).toString(), plan);
                    return;
                }
            }
        }
        fail(id, QStringLiteral("No matching release file was found for this system."));
    });
}

void ToolsManager::download(const QString& id, const QString& url, const Plan& plan)
{
    const QString file = binDir() + QStringLiteral("/.download-") + id + QStringLiteral(".tmp");
    auto out = std::make_shared<QFile>(file);
    if (!out->open(QIODevice::WriteOnly)) {
        fail(id, QStringLiteral("Cannot write to ") + binDir());
        return;
    }
    QNetworkReply* reply = m_nam.get(githubRequest(QUrl(url)));
    connect(reply, &QNetworkReply::readyRead, this, [reply, out]() { out->write(reply->readAll()); });
    connect(reply, &QNetworkReply::downloadProgress, this, [this, id](qint64 received, qint64 total) {
        emit installProgress(id, total > 0 ? static_cast<int>(received * 100 / total) : 0, QStringLiteral("Downloading..."));
    });
    connect(reply, &QNetworkReply::finished, this, [this, reply, out, id, file, plan]() {
        reply->deleteLater();
        out->write(reply->readAll());
        out->close();
        if (reply->error() != QNetworkReply::NoError) {
            QFile::remove(file);
            fail(id, QStringLiteral("Download failed: ") + reply->errorString());
            return;
        }
        finalize(id, file, plan);
    });
}

void ToolsManager::finalize(const QString& id, const QString& file, const Plan& plan)
{
    if (plan.archive) {
        extractArchive(id, file, plan);
        return;
    }
    const QString target = binDir() + QLatin1Char('/') + plan.binaries.value(0);
    QFile::remove(target);
    if (!QFile::rename(file, target)) {
        QFile::remove(file);
        fail(id, QStringLiteral("Could not install ") + target);
        return;
    }
    makeExecutable(target);
    if (id == QLatin1String("yt-dlp")) {
        QProcess check;
        check.start(target, {QStringLiteral("--version")});
        if (!check.waitForFinished(5000) || check.exitStatus() != QProcess::NormalExit || check.exitCode() != 0) {
            const QString errOut = QString::fromUtf8(check.readAllStandardError());
            QFile::remove(target);
            Q_UNUSED(errOut)
            fail(id, QStringLiteral("Downloaded yt-dlp binary failed integrity check (--version)."));
            return;
        }
    }
    emit installProgress(id, 100, QStringLiteral("Installed"));
    emit installFinished(id, true, target);
    m_busy = false;
    startNext();
}

void ToolsManager::extractArchive(const QString& id, const QString& file, const Plan& plan)
{
    emit installProgress(id, 100, QStringLiteral("Extracting..."));
    const QString dir = binDir() + QStringLiteral("/.extract-") + id;
    QDir(dir).removeRecursively();
    QDir().mkpath(dir);

    // tar (bsdtar on Windows 10+) extracts .zip and .tar.xz alike.
    auto* tar = new QProcess(this);
    connect(tar, &QProcess::finished, this, [this, tar, id, file, dir, plan](int code, QProcess::ExitStatus status) {
        tar->deleteLater();
        QFile::remove(file);
        if (status != QProcess::NormalExit || code != 0) {
            QDir(dir).removeRecursively();
            fail(id, QStringLiteral("Could not extract the archive (is tar available?)."));
            return;
        }
        int copied = 0;
        for (const QString& binary : plan.binaries) {
            QDirIterator it(dir, {binary}, QDir::Files, QDirIterator::Subdirectories);
            if (it.hasNext()) {
                const QString target = binDir() + QLatin1Char('/') + binary;
                QFile::remove(target);
                if (QFile::copy(it.next(), target)) {
                    makeExecutable(target);
                    ++copied;
                }
            }
        }
        QDir(dir).removeRecursively();
        if (copied == 0) {
            fail(id, QStringLiteral("The archive did not contain the expected program."));
            return;
        }
        emit installProgress(id, 100, QStringLiteral("Installed"));
        emit installFinished(id, true, binDir());
        m_busy = false;
        startNext();
    });
    connect(tar, &QProcess::errorOccurred, this, [this, tar, id, file, dir](QProcess::ProcessError e) {
        if (e != QProcess::FailedToStart) {
            return;
        }
        tar->deleteLater();
        QFile::remove(file);
        QDir(dir).removeRecursively();
        fail(id, QStringLiteral("tar was not found, so the archive could not be extracted."));
    });
    tar->start(QStringLiteral("tar"), {QStringLiteral("-xf"), file, QStringLiteral("-C"), dir});
}

// ---- Arch Linux system packages ------------------------------------------------------

QStringList ToolsManager::archMissingPackages() const
{
    QStringList packages;
    if (!isArch()) {
        return packages;
    }
    if (QStandardPaths::findExecutable(QStringLiteral("mpv")).isEmpty()) {
        packages << QStringLiteral("mpv");
    }
    const bool hasPipewirePulse = QProcess::execute(QStringLiteral("pacman"), {QStringLiteral("-Q"), QStringLiteral("pipewire-pulse")}) == 0;
    const bool hasPulse = QProcess::execute(QStringLiteral("pacman"), {QStringLiteral("-Q"), QStringLiteral("pulseaudio")}) == 0;
    if (!hasPipewirePulse && !hasPulse) {
        packages << QStringLiteral("pipewire-pulse");
    }
    if (QStandardPaths::findExecutable(QStringLiteral("aria2c")).isEmpty()) {
        packages << QStringLiteral("aria2");
    }
    return packages;
}

void ToolsManager::installArchPackages(const QStringList& packages)
{
    if (packages.isEmpty()) {
        emit archInstallFinished(true, QString());
        return;
    }
    auto* proc = new QProcess(this);
    proc->setProcessChannelMode(QProcess::MergedChannels);
    connect(proc, &QProcess::finished, this, [this, proc](int code, QProcess::ExitStatus status) {
        const QString output = QString::fromUtf8(proc->readAll()).right(600);
        proc->deleteLater();
        emit archInstallFinished(status == QProcess::NormalExit && code == 0, output);
        refresh();
    });
    connect(proc, &QProcess::errorOccurred, this, [this, proc](QProcess::ProcessError e) {
        if (e != QProcess::FailedToStart) {
            return;
        }
        proc->deleteLater();
        emit archInstallFinished(false, QStringLiteral("pkexec is not available."));
    });
    QStringList args = {QStringLiteral("pacman"), QStringLiteral("-S"), QStringLiteral("--needed"), QStringLiteral("--noconfirm")};
    args += packages;
    proc->start(QStringLiteral("pkexec"), args);
}

} // namespace audcalc
