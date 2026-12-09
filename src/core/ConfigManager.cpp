#include "core/ConfigManager.hpp"

#include <algorithm>

#include <QCoreApplication>
#include <QDir>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QSaveFile>
#include <QStandardPaths>

#include "core/ThemeManager.h"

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
const QString kDownloadFormat = QStringLiteral("downloadFormat");
const QString kNormalize    = QStringLiteral("normalizeAudio");
const QString kAutoQueue    = QStringLiteral("autoQueueRelated");
const QString kClipboard    = QStringLiteral("clipboardWatch");
const QString kNotice       = QStringLiteral("noticeAccepted");
const QString kLanguage     = QStringLiteral("language");
const QString kSmartFilter  = QStringLiteral("smartFilter");
const QString kDepCheck     = QStringLiteral("dependencyCheck");
const QString kMinToTray    = QStringLiteral("minimizeToTray");
const QString kEqPreset     = QStringLiteral("eqPreset");
const QString kEqGains      = QStringLiteral("eqGains");
const QString kEqPreamp     = QStringLiteral("eqPreamp");
const QString kLyricsFont   = QStringLiteral("lyricsFontSize");
const QString kSpatialMode  = QStringLiteral("spatialMode");
const QString kPlayerStyle  = QStringLiteral("playerStyle");

QJsonObject defaultValues()
{
    QString music = QStandardPaths::writableLocation(QStandardPaths::MusicLocation);
    if (music.isEmpty()) {
        music = QDir::homePath();
    }
    QJsonObject o;
    o.insert(kTheme, QStringLiteral("warm-parchment"));
    o.insert(kYtDlp, QStringLiteral("yt-dlp"));
    o.insert(kDownloadDir, music);
    o.insert(kAudioQuality, QStringLiteral("best"));
    o.insert(kVideoQuality, QStringLiteral("720"));
    o.insert(kSpotifyId, QString());
    o.insert(kSpotifySecret, QString());
    o.insert(kSpotifyToken, QString());
    o.insert(kDefaultMode, QStringLiteral("audio"));
    o.insert(kVolume, 100);
    o.insert(kDownloadFormat, QStringLiteral("audio:mp3"));
    o.insert(kNormalize, false);
    o.insert(kAutoQueue, false);
    o.insert(kClipboard, true);
    o.insert(kNotice, false);
    o.insert(kLanguage, QStringLiteral("en"));
    o.insert(kSmartFilter, true);
    o.insert(kDepCheck, true);
    o.insert(kMinToTray, false);
    o.insert(kEqPreset, QStringLiteral("Flat"));
    o.insert(kEqGains, QJsonArray{0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0});
    o.insert(kEqPreamp, 0.0);
    o.insert(kLyricsFont, 13);
    o.insert(kSpatialMode, QStringLiteral("off"));
    o.insert(kPlayerStyle, QStringLiteral("classic"));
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

QString ConfigManager::dataDir()
{
#ifdef Q_OS_WIN
    QString base = qEnvironmentVariable("LOCALAPPDATA");
    if (base.isEmpty()) {
        base = QStandardPaths::writableLocation(QStandardPaths::GenericDataLocation);
    }
#else
    QString base = qEnvironmentVariable("XDG_DATA_HOME");
    if (base.isEmpty()) {
        base = QDir::homePath() + QStringLiteral("/.local/share");
    }
#endif
    return QDir::cleanPath(base + QStringLiteral("/audcalc"));
}

QString ConfigManager::binDir()
{
    return dataDir() + QStringLiteral("/bin");
}

void ConfigManager::load()
{
    QJsonObject merged = defaultValues();

    bool recoveredCorrupt = false;
    QFile file(configFilePath());
    if (file.open(QIODevice::ReadOnly)) {
        const QByteArray raw = file.readAll();
        file.close();
        if (!raw.trimmed().isEmpty()) {
            QJsonParseError err{};
            const QJsonDocument doc = QJsonDocument::fromJson(raw, &err);
            if (err.error == QJsonParseError::NoError && doc.isObject()) {
                const QJsonObject stored = doc.object();
                for (auto it = stored.constBegin(); it != stored.constEnd(); ++it) {
                    merged.insert(it.key(), it.value());
                }
            } else {
                qWarning("audcalc: config.json is corrupt (%s); backing up and resetting defaults",
                         qPrintable(err.errorString()));
                const QString backup = configFilePath() + QStringLiteral(".corrupt");
                QFile::remove(backup);
                QFile::rename(configFilePath(), backup);
                recoveredCorrupt = true;
            }
        }
    }

    merged.insert(kSmartFilter, true);
    const QString theme = ThemeManager::normalizeThemeId(merged.value(kTheme).toString());
    merged.insert(kTheme, theme);

    const QString mode = merged.value(kDefaultMode).toString() == QLatin1String("video")
        ? QStringLiteral("video") : QStringLiteral("audio");
    merged.insert(kDefaultMode, mode);

    merged.insert(kVolume, std::clamp(merged.value(kVolume).toInt(100), 0, 100));

    const bool themeDiffers = m_data.value(kTheme).toString() != theme;
    m_data = merged;
    if (themeDiffers) {
        emit themeChanged(theme);
    }
    if (recoveredCorrupt) {
        save();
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
    return ThemeManager::normalizeThemeId(getString(kTheme));
}

void ConfigManager::setTheme(const QString& theme)
{
    const QString normalized = ThemeManager::normalizeThemeId(theme);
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

int ConfigManager::volume() const { return std::clamp(m_data.value(kVolume).toInt(100), 0, 100); }

QString ConfigManager::language() const
{
    return getString(kLanguage) == QLatin1String("ar") ? QStringLiteral("ar") : QStringLiteral("en");
}

void ConfigManager::setLanguage(const QString& language)
{
    setString(kLanguage, language == QLatin1String("ar") ? QStringLiteral("ar") : QStringLiteral("en"));
}

QString ConfigManager::downloadFormat() const
{
    const QString key = getString(kDownloadFormat);
    return key.isEmpty() ? QStringLiteral("audio:mp3") : key;
}
void ConfigManager::setDownloadFormat(const QString& key) { setString(kDownloadFormat, key); }

bool ConfigManager::getBool(const QString& key) const { return m_data.value(key).toBool(); }

void ConfigManager::setBool(const QString& key, bool value)
{
    if (m_data.contains(key) && m_data.value(key).toBool() == value) {
        return;
    }
    m_data.insert(key, value);
    emit settingsChanged();
}

bool ConfigManager::normalizeAudio() const { return getBool(kNormalize); }
void ConfigManager::setNormalizeAudio(bool on) { setBool(kNormalize, on); }
bool ConfigManager::autoQueueRelated() const { return getBool(kAutoQueue); }
void ConfigManager::setAutoQueueRelated(bool on) { setBool(kAutoQueue, on); }
bool ConfigManager::clipboardWatch() const { return m_data.value(kClipboard).toBool(true); }
void ConfigManager::setClipboardWatch(bool on) { setBool(kClipboard, on); }
bool ConfigManager::smartFilter() const { return true; }
void ConfigManager::setSmartFilter(bool) { setBool(kSmartFilter, true); }
bool ConfigManager::dependencyCheck() const { return m_data.value(kDepCheck).toBool(true); }
void ConfigManager::setDependencyCheck(bool on) { setBool(kDepCheck, on); }
bool ConfigManager::noticeAccepted() const { return getBool(kNotice); }
void ConfigManager::setNoticeAccepted(bool accepted) { setBool(kNotice, accepted); }

void ConfigManager::setVolume(int volume)
{
    const int clamped = std::clamp(volume, 0, 100);
    if (m_data.value(kVolume).toInt(-1) == clamped) {
        return;
    }
    m_data.insert(kVolume, clamped);
    emit settingsChanged();
}


bool ConfigManager::minimizeToTray() const { return getBool(kMinToTray); }
void ConfigManager::setMinimizeToTray(bool on) { setBool(kMinToTray, on); }

QString ConfigManager::eqPreset() const
{
    const QString p = getString(kEqPreset);
    return p.isEmpty() ? QStringLiteral("Flat") : p;
}
void ConfigManager::setEqPreset(const QString& preset) { setString(kEqPreset, preset); }

QList<double> ConfigManager::eqGains() const
{
    QList<double> out(10, 0.0);
    const QJsonArray arr = m_data.value(kEqGains).toArray();
    for (int i = 0; i < 10 && i < arr.size(); ++i) {
        out[i] = std::clamp(arr.at(i).toDouble(0.0), -12.0, 12.0);
    }
    return out;
}

void ConfigManager::setEqGains(const QList<double>& gains)
{
    QJsonArray arr;
    for (int i = 0; i < 10; ++i) {
        const double g = i < gains.size() ? std::clamp(gains.at(i), -12.0, 12.0) : 0.0;
        arr.append(g);
    }
    m_data.insert(kEqGains, arr);
    emit settingsChanged();
}

double ConfigManager::eqPreamp() const
{
    return std::clamp(m_data.value(kEqPreamp).toDouble(0.0), -12.0, 12.0);
}

void ConfigManager::setEqPreamp(double db)
{
    const double clamped = std::clamp(db, -12.0, 12.0);
    m_data.insert(kEqPreamp, clamped);
    emit settingsChanged();
}

int ConfigManager::lyricsFontSize() const
{
    return std::clamp(m_data.value(kLyricsFont).toInt(13), 9, 28);
}

void ConfigManager::setLyricsFontSize(int pt)
{
    const int clamped = std::clamp(pt, 9, 28);
    if (m_data.value(kLyricsFont).toInt(13) == clamped) {
        return;
    }
    m_data.insert(kLyricsFont, clamped);
    emit settingsChanged();
}

QString ConfigManager::spatialMode() const
{
    const QString m = getString(kSpatialMode);
    if (m == QLatin1String("surround") || m == QLatin1String("8d")) return m;
    return QStringLiteral("off");
}

void ConfigManager::setSpatialMode(const QString& mode)
{
    const QString m = (mode == QLatin1String("surround") || mode == QLatin1String("8d")) ? mode : QStringLiteral("off");
    setString(kSpatialMode, m);
}

QString ConfigManager::playerStyle() const
{
    const QString s = getString(kPlayerStyle);
    return s.isEmpty() ? QStringLiteral("classic") : s;
}

void ConfigManager::setPlayerStyle(const QString& style)
{
    setString(kPlayerStyle, style.isEmpty() ? QStringLiteral("classic") : style);
}

} // namespace audcalc
