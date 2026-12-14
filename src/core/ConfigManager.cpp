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

// v4.0 keys
const QString kSeekBarStyle     = QStringLiteral("seekBarStyle");
const QString kShowLyrics       = QStringLiteral("showLyricsInPlayer");
const QString kVisualizerStyle  = QStringLiteral("visualizerStyle");
const QString kBassBoost        = QStringLiteral("bassBoost");
const QString kTrebleBoost      = QStringLiteral("trebleBoost");
const QString kVolumeBoost      = QStringLiteral("volumeBoost");
const QString kNatureSound      = QStringLiteral("natureSound");
const QString kNatureVolume     = QStringLiteral("natureSoundVolume");
const QString kMinAudioDurSec   = QStringLiteral("minAudioDurationSec");
const QString kExcludedFolders  = QStringLiteral("excludedFolders");
const QString kIncludedFolders  = QStringLiteral("includedFolders");
const QString kTrackSortOrder   = QStringLiteral("trackSortOrder");
const QString kRepositories     = QStringLiteral("repositories");
const QString kQuranEtag        = QStringLiteral("quranSuggestionsEtag");
const QString kLecturesEtag     = QStringLiteral("lecturesSuggestionsEtag");

QJsonArray defaultRepositoriesJson()
{
    QJsonArray arr;
    for (const AudioRepositoryConfig& r : ConfigManager::defaultRepositories()) {
        arr.append(r.toJson());
    }
    return arr;
}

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

    // v4.0 defaults
    o.insert(kSeekBarStyle, QStringLiteral("regular"));
    o.insert(kShowLyrics, true);
    o.insert(kVisualizerStyle, QStringLiteral("wave"));
    o.insert(kBassBoost, 0);
    o.insert(kTrebleBoost, 0);
    o.insert(kVolumeBoost, 0);
    o.insert(kNatureSound, QStringLiteral("off"));
    o.insert(kNatureVolume, 40);
    o.insert(kMinAudioDurSec, 0);
    o.insert(kExcludedFolders, QJsonArray{});
    o.insert(kIncludedFolders, QJsonArray{});
    o.insert(kTrackSortOrder, QStringLiteral("title_asc"));
    o.insert(kRepositories, defaultRepositoriesJson());
    o.insert(kQuranEtag, QString());
    o.insert(kLecturesEtag, QString());
    return o;
}

QString configFilePath()
{
    return ConfigManager::configDir() + QStringLiteral("/config.json");
}

} // namespace

QList<AudioRepositoryConfig> ConfigManager::defaultRepositories()
{
    return {
        {QStringLiteral("mp3quran"), QStringLiteral("MP3Quran (Audio Quran)"), QStringLiteral("mp3quran"),
         QStringLiteral("https://www.mp3quran.net/api/v3"), QString(), QStringLiteral("mp3"), true, 1},
        {QStringLiteral("quranicaudio"), QStringLiteral("Quranicaudio.com"), QStringLiteral("quranicaudio"),
         QStringLiteral("https://quranicaudio.com/api"), QString(), QStringLiteral("mp3"), true, 2},
        {QStringLiteral("archive_org"), QStringLiteral("Internet Archive (Archive.org)"), QStringLiteral("archive_org"),
         QStringLiteral("https://archive.org"), QString(), QStringLiteral("any"), true, 3},
        {QStringLiteral("youtube_music"), QStringLiteral("YouTube Music"), QStringLiteral("youtubemusic"),
         QStringLiteral("https://music.youtube.com"), QString(), QStringLiteral("any"), true, 4},
        {QStringLiteral("youtube"), QStringLiteral("YouTube"), QStringLiteral("youtube"),
         QStringLiteral("https://www.youtube.com"), QString(), QStringLiteral("any"), true, 5},
        {QStringLiteral("soundcloud"), QStringLiteral("SoundCloud"), QStringLiteral("soundcloud"),
         QStringLiteral("https://soundcloud.com"), QString(), QStringLiteral("any"), true, 6},
        {QStringLiteral("spotify"), QStringLiteral("Spotify (Metadata Bridge)"), QStringLiteral("spotify"),
         QStringLiteral("https://api.spotify.com"), QString(), QStringLiteral("any"), true, 7},
    };
}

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

QStringList ConfigManager::getStringList(const QString& key) const
{
    QStringList out;
    const QJsonArray arr = m_data.value(key).toArray();
    for (const QJsonValue& v : arr) {
        const QString s = v.toString();
        if (!s.isEmpty()) out.append(s);
    }
    return out;
}

void ConfigManager::setStringList(const QString& key, const QStringList& list)
{
    QJsonArray arr;
    for (const QString& s : list) {
        if (!s.isEmpty()) arr.append(s);
    }
    m_data.insert(key, arr);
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

// ---- v4.0 settings ----
QString ConfigManager::seekBarStyle() const
{
    const QString s = getString(kSeekBarStyle);
    if (s == QLatin1String("waveform") || s == QLatin1String("pill") || s == QLatin1String("segmented")) {
        return s;
    }
    return QStringLiteral("regular");
}

void ConfigManager::setSeekBarStyle(const QString& style)
{
    setString(kSeekBarStyle, style.isEmpty() ? QStringLiteral("regular") : style);
}

bool ConfigManager::showLyricsInPlayer() const
{
    return m_data.value(kShowLyrics).toBool(true);
}

void ConfigManager::setShowLyricsInPlayer(bool show)
{
    setBool(kShowLyrics, show);
}

QString ConfigManager::visualizerStyle() const
{
    const QString s = getString(kVisualizerStyle);
    if (s == QLatin1String("bars") || s == QLatin1String("ring") || s == QLatin1String("spectrum")) {
        return s;
    }
    return QStringLiteral("wave");
}

void ConfigManager::setVisualizerStyle(const QString& style)
{
    setString(kVisualizerStyle, style.isEmpty() ? QStringLiteral("wave") : style);
}

int ConfigManager::bassBoost() const { return std::clamp(m_data.value(kBassBoost).toInt(0), 0, 100); }
void ConfigManager::setBassBoost(int value)
{
    m_data.insert(kBassBoost, std::clamp(value, 0, 100));
    emit settingsChanged();
}

int ConfigManager::trebleBoost() const { return std::clamp(m_data.value(kTrebleBoost).toInt(0), 0, 100); }
void ConfigManager::setTrebleBoost(int value)
{
    m_data.insert(kTrebleBoost, std::clamp(value, 0, 100));
    emit settingsChanged();
}

int ConfigManager::volumeBoost() const { return std::clamp(m_data.value(kVolumeBoost).toInt(0), 0, 100); }
void ConfigManager::setVolumeBoost(int value)
{
    m_data.insert(kVolumeBoost, std::clamp(value, 0, 100));
    emit settingsChanged();
}

QString ConfigManager::natureSound() const
{
    const QString s = getString(kNatureSound);
    if (s == QLatin1String("rain") || s == QLatin1String("wind")
        || s == QLatin1String("birds") || s == QLatin1String("crickets")) {
        return s;
    }
    return QStringLiteral("off");
}

void ConfigManager::setNatureSound(const QString& sound)
{
    setString(kNatureSound, sound.isEmpty() ? QStringLiteral("off") : sound);
}

int ConfigManager::natureSoundVolume() const
{
    return std::clamp(m_data.value(kNatureVolume).toInt(40), 0, 100);
}

void ConfigManager::setNatureSoundVolume(int vol)
{
    m_data.insert(kNatureVolume, std::clamp(vol, 0, 100));
    emit settingsChanged();
}

int ConfigManager::minAudioDurationSec() const
{
    return std::clamp(m_data.value(kMinAudioDurSec).toInt(0), 0, 300);
}

void ConfigManager::setMinAudioDurationSec(int sec)
{
    m_data.insert(kMinAudioDurSec, std::clamp(sec, 0, 300));
    emit settingsChanged();
}

QStringList ConfigManager::excludedFolders() const { return getStringList(kExcludedFolders); }
void ConfigManager::setExcludedFolders(const QStringList& folders) { setStringList(kExcludedFolders, folders); }
QStringList ConfigManager::includedFolders() const { return getStringList(kIncludedFolders); }
void ConfigManager::setIncludedFolders(const QStringList& folders) { setStringList(kIncludedFolders, folders); }

QString ConfigManager::trackSortOrder() const
{
    const QString s = getString(kTrackSortOrder);
    return s.isEmpty() ? QStringLiteral("title_asc") : s;
}
void ConfigManager::setTrackSortOrder(const QString& order)
{
    setString(kTrackSortOrder, order.isEmpty() ? QStringLiteral("title_asc") : order);
}

QList<AudioRepositoryConfig> ConfigManager::repositories() const
{
    QList<AudioRepositoryConfig> out;
    const QJsonArray arr = m_data.value(kRepositories).toArray();
    for (const QJsonValue& v : arr) {
        if (v.isObject()) {
            out.append(AudioRepositoryConfig::fromJson(v.toObject()));
        }
    }
    if (out.isEmpty()) {
        return defaultRepositories();
    }
    std::sort(out.begin(), out.end(), [](const AudioRepositoryConfig& a, const AudioRepositoryConfig& b) {
        return a.priority < b.priority;
    });
    return out;
}

void ConfigManager::setRepositories(const QList<AudioRepositoryConfig>& repos)
{
    QJsonArray arr;
    for (const AudioRepositoryConfig& r : repos) {
        arr.append(r.toJson());
    }
    m_data.insert(kRepositories, arr);
    emit settingsChanged();
}

QString ConfigManager::quranSuggestionsEtag() const { return getString(kQuranEtag); }
void ConfigManager::setQuranSuggestionsEtag(const QString& etag) { setString(kQuranEtag, etag); }
QString ConfigManager::lecturesSuggestionsEtag() const { return getString(kLecturesEtag); }
void ConfigManager::setLecturesSuggestionsEtag(const QString& etag) { setString(kLecturesEtag, etag); }

} // namespace audcalc
