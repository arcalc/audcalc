#pragma once

#include <QJsonObject>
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

    int volume() const;                      // 0..100
    void setVolume(int volume);

signals:
    void themeChanged(const QString& theme);
    void settingsChanged();

private:
    explicit ConfigManager(QObject* parent = nullptr);
    ~ConfigManager() override = default;

    QString getString(const QString& key) const;
    void setString(const QString& key, const QString& value);

    QJsonObject m_data;
};

} // namespace audcalc
