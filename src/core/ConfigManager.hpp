#pragma once

#include <QJsonArray>
#include <QJsonObject>
#include <QList>
#include <QObject>
#include <QString>
#include <QStringList>

namespace audcalc {

struct AudioRepositoryConfig {
    QString id;
    QString name;
    QString type;         // "archive_org", "mp3quran", "quranicaudio", "youtube", "youtubemusic", "soundcloud", "spotify", "custom"
    QString endpointUrl;
    QString collectionId; // optional Archive.org collection or custom tag
    QString formatFilter; // "any", "flac", "mp3", "opus", "m4a"
    bool    enabled = true;
    int     priority = 0;

    QJsonObject toJson() const
    {
        return QJsonObject{
            {QStringLiteral("id"), id},
            {QStringLiteral("name"), name},
            {QStringLiteral("type"), type},
            {QStringLiteral("endpointUrl"), endpointUrl},
            {QStringLiteral("collectionId"), collectionId},
            {QStringLiteral("formatFilter"), formatFilter},
            {QStringLiteral("enabled"), enabled},
            {QStringLiteral("priority"), priority},
        };
    }

    static AudioRepositoryConfig fromJson(const QJsonObject& o)
    {
        AudioRepositoryConfig r;
        r.id           = o.value(QStringLiteral("id")).toString();
        r.name         = o.value(QStringLiteral("name")).toString();
        r.type         = o.value(QStringLiteral("type")).toString();
        r.endpointUrl  = o.value(QStringLiteral("endpointUrl")).toString();
        r.collectionId = o.value(QStringLiteral("collectionId")).toString();
        r.formatFilter = o.value(QStringLiteral("formatFilter")).toString(QStringLiteral("any"));
        r.enabled      = o.value(QStringLiteral("enabled")).toBool(true);
        r.priority     = o.value(QStringLiteral("priority")).toInt(0);
        return r;
    }
};

// Application settings stored as JSON in:
//   Linux:   $XDG_CONFIG_HOME/audcalc (default ~/.config/audcalc)
//   Windows: %APPDATA%\audcalc
class ConfigManager : public QObject {
    Q_OBJECT

public:
    static ConfigManager& instance();

    static QString configDir();
    static QString cacheDir();
    static QString dataDir();   // ~/.local/share/audcalc or %LOCALAPPDATA%\audcalc
    static QString binDir();    // dataDir()/bin: tools installed by the Tools & Plugins manager

    void load();
    void save();

    QString theme() const;
    void setTheme(const QString& theme);

    QString ytDlpPath() const;
    void setYtDlpPath(const QString& path);

    QString downloadDir() const;
    void setDownloadDir(const QString& dir);

    QString preferredAudioQuality() const;   // "best", "high", "medium"
    void setPreferredAudioQuality(const QString& quality);

    QString preferredVideoQuality() const;   // "360", "480", "720", "1080", "best"
    void setPreferredVideoQuality(const QString& quality);

    QString spotifyClientId() const;
    void setSpotifyClientId(const QString& id);

    QString spotifyClientSecret() const;
    void setSpotifyClientSecret(const QString& secret);

    QString spotifyAccessToken() const;
    void setSpotifyAccessToken(const QString& token);

    QString defaultMode() const;             // "audio" or "video"
    void setDefaultMode(const QString& mode);

    int volume() const;                      // 0..100 (default 100)
    void setVolume(int volume);

    QString language() const;                // "en" (default) or "ar"
    void setLanguage(const QString& language);

    QString downloadFormat() const;          // e.g. "audio:mp3", "video:720" (see DownloadFormats.hpp)
    void setDownloadFormat(const QString& key);

    bool normalizeAudio() const;             // mpv dynaudnorm loudness normalization
    void setNormalizeAudio(bool on);
    bool autoQueueRelated() const;           // append related tracks when the queue ends
    void setAutoQueueRelated(bool on);
    bool clipboardWatch() const;             // offer to play/download copied links
    void setClipboardWatch(bool on);
    bool smartFilter() const;                // hide results with "music"/mahraganat words (default on)
    void setSmartFilter(bool on);
    bool dependencyCheck() const;            // offer to install missing tools at startup (default on)
    void setDependencyCheck(bool on);
    bool noticeAccepted() const;             // first-launch responsibility notice dismissed
    void setNoticeAccepted(bool accepted);

    bool minimizeToTray() const;
    void setMinimizeToTray(bool on);

    QString eqPreset() const;
    void setEqPreset(const QString& preset);
    QList<double> eqGains() const;
    void setEqGains(const QList<double>& gains);
    double eqPreamp() const;
    void setEqPreamp(double db);

    int lyricsFontSize() const;
    void setLyricsFontSize(int pt);

    QString spatialMode() const;             // "off", "surround", or "8d"
    void setSpatialMode(const QString& mode);

    QString playerStyle() const;             // "classic", "ring", "full_art", "record", "cassette", "video_art", "vintage_radio"
    void setPlayerStyle(const QString& style);

    // ---- v4.0 settings ----
    QString seekBarStyle() const;            // "regular", "waveform", "pill", "segmented"
    void setSeekBarStyle(const QString& style);

    bool showLyricsInPlayer() const;
    void setShowLyricsInPlayer(bool show);

    QString visualizerStyle() const;         // "wave", "bars", "ring", "spectrum"
    void setVisualizerStyle(const QString& style);

    int bassBoost() const;                   // 0..100
    void setBassBoost(int value);
    int trebleBoost() const;                 // 0..100
    void setTrebleBoost(int value);
    int volumeBoost() const;                 // 0..100
    void setVolumeBoost(int value);

    QString natureSound() const;             // "off", "rain", "wind", "birds", "crickets"
    void setNatureSound(const QString& sound);
    int natureSoundVolume() const;           // 0..100
    void setNatureSoundVolume(int vol);

    int minAudioDurationSec() const;         // 0..300
    void setMinAudioDurationSec(int sec);

    QStringList excludedFolders() const;
    void setExcludedFolders(const QStringList& folders);
    QStringList includedFolders() const;
    void setIncludedFolders(const QStringList& folders);

    QString trackSortOrder() const;          // "title_asc", "title_desc", "artist", "duration_desc", "date_added"
    void setTrackSortOrder(const QString& order);

    QList<AudioRepositoryConfig> repositories() const;
    void setRepositories(const QList<AudioRepositoryConfig>& repos);
    static QList<AudioRepositoryConfig> defaultRepositories();

    QString quranSuggestionsEtag() const;
    void setQuranSuggestionsEtag(const QString& etag);
    QString lecturesSuggestionsEtag() const;
    void setLecturesSuggestionsEtag(const QString& etag);

signals:
    void themeChanged(const QString& theme);
    void settingsChanged();

private:
    explicit ConfigManager(QObject* parent = nullptr);
    ~ConfigManager() override = default;

    QString getString(const QString& key) const;
    void setString(const QString& key, const QString& value);
    bool getBool(const QString& key) const;
    void setBool(const QString& key, bool value);
    QStringList getStringList(const QString& key) const;
    void setStringList(const QString& key, const QStringList& list);

    QJsonObject m_data;
};

} // namespace audcalc
