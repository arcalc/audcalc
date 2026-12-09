#pragma once

#include <QJsonObject>
#include <QList>
#include <QObject>
#include <QString>

namespace audcalc {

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

    QJsonObject m_data;
};

} // namespace audcalc
