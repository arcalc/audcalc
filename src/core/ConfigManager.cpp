#include "core/ConfigManager.hpp"

#include <algorithm>

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QJsonDocument>
#include <QSaveFile>
#include <QStandardPaths>

namespace audcalc {

namespace {

const QString kTheme        = QStringLiteral("theme");
const QString kYtDlp        = QStringLiteral("ytDlpPath");
const QString kDownloadDir  = QStringLiteral("downloadDir");
const QString kAudioQuality = QStringLiteral("preferredAudioQuality");
const QString kVideoQuality = QStringLiteral("preferredVideoQuality");
const QString kSpotifyId    = QStringLiteral("spotifyClientId");
const QString kSpotifySecret = QStringLiteral("spotifyClientSecret");
const QString kSpotifyToken = QStringLiteral("spotifyAccessToken");
const QString kDefaultMode  = QStringLiteral("defaultMode");
const QString kVolume       = QStringLiteral("volume");

QJsonObject defaultValues()
{
    QString music = QStandardPaths::writableLocation(QStandardPaths::MusicLocation);
    if (music.isEmpty()) {
        music = QDir::homePath();
    }
    QJsonObject o;
    o.insert(kTheme, QStringLiteral("light"));
    o.insert(kYtDlp, QStringLiteral("yt-dlp"));
    o.insert(kDownloadDir, music);
    o.insert(kAudioQuality, QStringLiteral("best"));
    o.insert(kVideoQuality, QStringLiteral("720"));
    o.insert(kSpotifyId, QString());
    o.insert(kSpotifySecret, QString());
    o.insert(kSpotifyToken, QString());
    o.insert(kDefaultMode, QStringLiteral("audio"));
    o.insert(kVolume, 80);
    return o;
}

QString configFilePath()
{
    return ConfigManager::configDir() + QStringLiteral("/config.json");
}

} // namespace

ConfigManager& ConfigManager::instance()
{
    static ConfigManager* inst = new ConfigManager(QCoreApplication::instance());
    return *inst;
}

ConfigManager::ConfigManager(QObject* parent)
    : QObject(parent)
    , m_data(defaultValues())
{
}

QString ConfigManager::configDir()
{
#ifdef Q_OS_WIN
    QString base = qEnvironmentVariable("APPDATA");
    if (base.isEmpty()) {
        base = QStandardPaths::writableLocation(QStandardPaths::GenericConfigLocation);
    }
#else
    QString base = qEnvironmentVariable("XDG_CONFIG_HOME");
    if (base.isEmpty()) {
        base = QDir::homePath() + QStringLiteral("/.config");
    }
#endif
    return QDir::cleanPath(base + QStringLiteral("/audcalc"));
}

QString ConfigManager::cacheDir()
{
#ifdef Q_OS_WIN
    QString base = qEnvironmentVariable("LOCALAPPDATA");
    if (base.isEmpty()) {
        base = QStandardPaths::writableLocation(QStandardPaths::GenericCacheLocation);
    }
    return QDir::cleanPath(base + QStringLiteral("/audcalc/cache"));
#else
    QString base = qEnvironmentVariable("XDG_CACHE_HOME");
    if (base.isEmpty()) {
        base = QDir::homePath() + QStringLiteral("/.cache");
    }
    return QDir::cleanPath(base + QStringLiteral("/audcalc"));
#endif
}

void ConfigManager::load()
{
    QJsonObject merged = defaultValues();

    QFile file(configFilePath());
    if (file.open(QIODevice::ReadOnly)) {
        const QJsonDocument doc = QJsonDocument::fromJson(file.readAll());
        if (doc.isObject()) {
            const QJsonObject stored = doc.object();
            for (auto it = stored.constBegin(); it != stored.constEnd(); ++it) {
                merged.insert(it.key(), it.value());
            }
        }
    }

    const QString theme = merged.value(kTheme).toString() == QLatin1String("dark")
        ? QStringLiteral("dark") : QStringLiteral("light");
    merged.insert(kTheme, theme);

    const QString mode = merged.value(kDefaultMode).toString() == QLatin1String("video")
        ? QStringLiteral("video") : QStringLiteral("audio");
    merged.insert(kDefaultMode, mode);

    merged.insert(kVolume, std::clamp(merged.value(kVolume).toInt(80), 0, 100));

    const bool themeDiffers = m_data.value(kTheme).toString() != theme;
    m_data = merged;
    if (themeDiffers) {
        emit themeChanged(theme);
    }
    emit settingsChanged();
}

void ConfigManager::save()
{
    QDir().mkpath(configDir());
    QSaveFile file(configFilePath());
    if (!file.open(QIODevice::WriteOnly)) {
        qWarning("audcalc: cannot write %s", qPrintable(configFilePath()));
        return;
    }
    file.write(QJsonDocument(m_data).toJson(QJsonDocument::Indented));
    if (!file.commit()) {
        qWarning("audcalc: failed to save settings");
    }
}

QString ConfigManager::getString(const QString& key) const
{
    return m_data.value(key).toString();
}

void ConfigManager::setString(const QString& key, const QString& value)
{
    if (m_data.value(key).toString() == value) {
        return;
    }
    m_data.insert(key, value);
    emit settingsChanged();
}

QString ConfigManager::theme() const
{
    return getString(kTheme) == QLatin1String("dark") ? QStringLiteral("dark") : QStringLiteral("light");
}

void ConfigManager::setTheme(const QString& theme)
{
    const QString normalized = theme == QLatin1String("dark") ? QStringLiteral("dark") : QStringLiteral("light");
    if (getString(kTheme) == normalized) {
        return;
    }
    m_data.insert(kTheme, normalized);
    emit themeChanged(normalized);
    emit settingsChanged();
}

QString ConfigManager::ytDlpPath() const
{
    const QString path = getString(kYtDlp).trimmed();
    return path.isEmpty() ? QStringLiteral("yt-dlp") : path;
}

void ConfigManager::setYtDlpPath(const QString& path) { setString(kYtDlp, path.trimmed()); }

QString ConfigManager::downloadDir() const
{
    const QString dir = getString(kDownloadDir);
    return dir.isEmpty() ? QDir::homePath() : dir;
}

void ConfigManager::setDownloadDir(const QString& dir) { setString(kDownloadDir, dir); }

QString ConfigManager::preferredAudioQuality() const { return getString(kAudioQuality); }
void ConfigManager::setPreferredAudioQuality(const QString& quality) { setString(kAudioQuality, quality); }

QString ConfigManager::preferredVideoQuality() const { return getString(kVideoQuality); }
void ConfigManager::setPreferredVideoQuality(const QString& quality) { setString(kVideoQuality, quality); }

QString ConfigManager::spotifyClientId() const { return getString(kSpotifyId); }
void ConfigManager::setSpotifyClientId(const QString& id) { setString(kSpotifyId, id.trimmed()); }

QString ConfigManager::spotifyClientSecret() const { return getString(kSpotifySecret); }
void ConfigManager::setSpotifyClientSecret(const QString& secret) { setString(kSpotifySecret, secret.trimmed()); }

QString ConfigManager::spotifyAccessToken() const { return getString(kSpotifyToken); }
void ConfigManager::setSpotifyAccessToken(const QString& token) { setString(kSpotifyToken, token.trimmed()); }

QString ConfigManager::defaultMode() const
{
    return getString(kDefaultMode) == QLatin1String("video") ? QStringLiteral("video") : QStringLiteral("audio");
}

void ConfigManager::setDefaultMode(const QString& mode)
{
    setString(kDefaultMode, mode == QLatin1String("video") ? QStringLiteral("video") : QStringLiteral("audio"));
}

int ConfigManager::volume() const { return std::clamp(m_data.value(kVolume).toInt(80), 0, 100); }

void ConfigManager::setVolume(int volume)
{
    const int clamped = std::clamp(volume, 0, 100);
    if (m_data.value(kVolume).toInt(-1) == clamped) {
        return;
    }
    m_data.insert(kVolume, clamped);
    emit settingsChanged();
}

} // namespace audcalc
