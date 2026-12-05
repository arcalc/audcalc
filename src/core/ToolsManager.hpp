#pragma once

#include <QList>
#include <QNetworkAccessManager>
#include <QObject>
#include <QStringList>

#include <memory>

class QFile;

namespace audcalc {

// Detects the helper tools audcalc relies on (yt-dlp, ffmpeg, ffprobe, aria2c, mpv, a JS
// runtime, spotDL) and installs official standalone release binaries into audcalc's own
// bin directory (~/.local/share/audcalc/bin, or %LOCALAPPDATA%\audcalc\bin). No sudo is
// needed; the directory is prepended to PATH for this process and its children.
class ToolsManager : public QObject {
    Q_OBJECT

public:
    struct Tool {
        QString id;
        QString name;
        QString binary;
        bool    required = false;      // audcalc does not work well without it
        bool    recommended = false;   // missing is reported at startup
        bool    installed = false;
        QString path;
        QString version;
        bool    installable = false;   // an official standalone release exists for this OS/CPU
        QString note;                  // how to get it when it cannot be installed here
        bool    managed = false;       // lives in audcalc's local bin directory
    };

    explicit ToolsManager(QObject* parent = nullptr);

    static QString binDir();
    static void applyLocalBinToPath();
    static bool isArch();

    const QList<Tool>& tools() const { return m_tools; }
    const Tool* tool(const QString& id) const;
    QList<Tool> missing() const;              // required or recommended tools that are not installed
    bool busy() const { return m_busy; }

    void refresh();                           // detect paths and versions (async), then toolsChanged()
    void install(const QString& id);
    void installMany(const QStringList& ids); // sequential

    QStringList archMissingPackages() const;  // system packages worth installing with pacman
    void installArchPackages(const QStringList& packages);

signals:
    void toolsChanged();
    void installProgress(const QString& id, int percent, const QString& message);
    void installFinished(const QString& id, bool ok, const QString& message);
    void archInstallFinished(bool ok, const QString& output);

private:
    struct Plan {
        QString          directUrl;      // used as is when set
        QString          repo;           // otherwise: latest GitHub release of owner/name
        QStringList      patterns;       // regular expressions matched against asset names
        QStringList      binaries;       // files to extract (archives) or the single target name
        bool             archive = false;
    };

    QList<Tool> baseTools() const;
    bool planFor(const QString& id, Plan* plan) const;
    static QString locate(const QString& binary);
    void startNext();
    void fail(const QString& id, const QString& message);
    void download(const QString& id, const QString& url, const Plan& plan);
    void finalize(const QString& id, const QString& file, const Plan& plan);
    void extractArchive(const QString& id, const QString& file, const Plan& plan);

    QNetworkAccessManager m_nam;
    QList<Tool>  m_tools;
    QStringList  m_queue;
    bool         m_busy = false;
    int          m_pendingDetect = 0;
    quint64      m_generation = 0;
};

} // namespace audcalc
