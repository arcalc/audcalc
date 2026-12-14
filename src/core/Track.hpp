#pragma once

#include <QJsonArray>
#include <QJsonObject>
#include <QList>
#include <QMetaType>
#include <QString>
#include <QUrl>

namespace audcalc {

enum class Source {
    YouTube,
    YouTubeMusic,
    SoundCloud,
    Spotify,
    ArchiveOrg,
    MP3Quran,
    QuranicAudio,
    Islamway,
    CustomRepo,
    Local
};

inline QString sourceToString(Source s)
{
    switch (s) {
    case Source::YouTube:      return QStringLiteral("youtube");
    case Source::YouTubeMusic: return QStringLiteral("youtubemusic");
    case Source::SoundCloud:   return QStringLiteral("soundcloud");
    case Source::Spotify:      return QStringLiteral("spotify");
    case Source::ArchiveOrg:   return QStringLiteral("archiveorg");
    case Source::MP3Quran:     return QStringLiteral("mp3quran");
    case Source::QuranicAudio: return QStringLiteral("quranicaudio");
    case Source::Islamway:     return QStringLiteral("islamway");
    case Source::CustomRepo:   return QStringLiteral("customrepo");
    case Source::Local:        return QStringLiteral("local");
    }
    return QStringLiteral("local");
}

inline Source sourceFromString(const QString& s)
{
    const QString lower = s.trimmed().toLower();
    if (lower == QLatin1String("youtube"))      return Source::YouTube;
    if (lower == QLatin1String("youtubemusic")) return Source::YouTubeMusic;
    if (lower == QLatin1String("soundcloud"))   return Source::SoundCloud;
    if (lower == QLatin1String("spotify"))      return Source::Spotify;
    if (lower == QLatin1String("archiveorg") || lower == QLatin1String("archive_org"))
        return Source::ArchiveOrg;
    if (lower == QLatin1String("mp3quran") || lower == QLatin1String("mp3_quran"))
        return Source::MP3Quran;
    if (lower == QLatin1String("quranicaudio") || lower == QLatin1String("quranic_audio"))
        return Source::QuranicAudio;
    if (lower == QLatin1String("islamway"))     return Source::Islamway;
    if (lower == QLatin1String("customrepo") || lower == QLatin1String("custom_repo"))
        return Source::CustomRepo;
    return Source::Local;
}

inline QString sourceDisplayName(Source s)
{
    switch (s) {
    case Source::YouTube:      return QStringLiteral("YouTube");
    case Source::YouTubeMusic: return QStringLiteral("YouTube Music");
    case Source::SoundCloud:   return QStringLiteral("SoundCloud");
    case Source::Spotify:      return QStringLiteral("Spotify");
    case Source::ArchiveOrg:   return QStringLiteral("Archive.org");
    case Source::MP3Quran:     return QStringLiteral("MP3Quran");
    case Source::QuranicAudio: return QStringLiteral("Quranicaudio");
    case Source::Islamway:     return QStringLiteral("Islamway");
    case Source::CustomRepo:   return QStringLiteral("Custom Repo");
    case Source::Local:        return QStringLiteral("Local");
    }
    return QStringLiteral("Local");
}

struct Artist {
    QString id;
    QString name;
    Source  source = Source::Local;
    QUrl    imageUrl;

    QJsonObject toJson() const
    {
        return QJsonObject{
            {QStringLiteral("id"), id},
            {QStringLiteral("name"), name},
            {QStringLiteral("source"), sourceToString(source)},
            {QStringLiteral("imageUrl"), imageUrl.toString()},
        };
    }

    static Artist fromJson(const QJsonObject& o)
    {
        Artist a;
        a.id       = o.value(QStringLiteral("id")).toString();
        a.name     = o.value(QStringLiteral("name")).toString();
        a.source   = sourceFromString(o.value(QStringLiteral("source")).toString());
        a.imageUrl = QUrl(o.value(QStringLiteral("imageUrl")).toString());
        return a;
    }
};

struct Track {
    QString id;                 // provider-specific id
    Source  source = Source::Local;
    QString title;
    QString artist;
    QString album;
    QString category;           // e.g. "Music", "Quran", "Lecture"
    QString isrc;               // used for Spotify bridging
    qint64  durationMs = 0;
    QUrl    webUrl;             // canonical page URL or direct stream URL
    QUrl    coverUrl;
    bool    hasVideo = false;   // true when a video stream can be played

    // Globally unique key across providers, e.g. "youtube:dQw4w9WgXcQ".
    QString uid() const { return sourceToString(source) + QLatin1Char(':') + id; }

    bool isValid() const { return !id.isEmpty() && !title.isEmpty(); }

    QString durationText() const
    {
        const qint64 total = durationMs / 1000;
        const qint64 h = total / 3600;
        const qint64 m = (total % 3600) / 60;
        const qint64 s = total % 60;
        if (h > 0) {
            return QStringLiteral("%1:%2:%3").arg(h).arg(m, 2, 10, QLatin1Char('0')).arg(s, 2, 10, QLatin1Char('0'));
        }
        return QStringLiteral("%1:%2").arg(m).arg(s, 2, 10, QLatin1Char('0'));
    }

    QJsonObject toJson() const
    {
        return QJsonObject{
            {QStringLiteral("id"), id},
            {QStringLiteral("source"), sourceToString(source)},
            {QStringLiteral("title"), title},
            {QStringLiteral("artist"), artist},
            {QStringLiteral("album"), album},
            {QStringLiteral("category"), category},
            {QStringLiteral("isrc"), isrc},
            {QStringLiteral("durationMs"), durationMs},
            {QStringLiteral("webUrl"), webUrl.toString()},
            {QStringLiteral("coverUrl"), coverUrl.toString()},
            {QStringLiteral("hasVideo"), hasVideo},
        };
    }

    static Track fromJson(const QJsonObject& o)
    {
        Track t;
        t.id         = o.value(QStringLiteral("id")).toString();
        t.source     = sourceFromString(o.value(QStringLiteral("source")).toString());
        t.title      = o.value(QStringLiteral("title")).toString();
        t.artist     = o.value(QStringLiteral("artist")).toString();
        t.album      = o.value(QStringLiteral("album")).toString();
        t.category   = o.value(QStringLiteral("category")).toString();
        t.isrc       = o.value(QStringLiteral("isrc")).toString();
        t.durationMs = static_cast<qint64>(o.value(QStringLiteral("durationMs")).toDouble());
        t.webUrl     = QUrl(o.value(QStringLiteral("webUrl")).toString());
        t.coverUrl   = QUrl(o.value(QStringLiteral("coverUrl")).toString());
        t.hasVideo   = o.value(QStringLiteral("hasVideo")).toBool();
        return t;
    }

    bool operator==(const Track& other) const { return source == other.source && id == other.id; }
    bool operator!=(const Track& other) const { return !(*this == other); }
};

struct Album {
    QString       id;
    QString       title;
    QString       artist;
    Source        source = Source::Local;
    QUrl          coverUrl;
    int           year = 0;
    QList<Track>  tracks;

    QJsonObject toJson() const
    {
        QJsonArray arr;
        for (const Track& t : tracks) arr.append(t.toJson());
        return QJsonObject{
            {QStringLiteral("id"), id},
            {QStringLiteral("title"), title},
            {QStringLiteral("artist"), artist},
            {QStringLiteral("source"), sourceToString(source)},
            {QStringLiteral("coverUrl"), coverUrl.toString()},
            {QStringLiteral("year"), year},
            {QStringLiteral("tracks"), arr},
        };
    }

    static Album fromJson(const QJsonObject& o)
    {
        Album a;
        a.id       = o.value(QStringLiteral("id")).toString();
        a.title    = o.value(QStringLiteral("title")).toString();
        a.artist   = o.value(QStringLiteral("artist")).toString();
        a.source   = sourceFromString(o.value(QStringLiteral("source")).toString());
        a.coverUrl = QUrl(o.value(QStringLiteral("coverUrl")).toString());
        a.year     = o.value(QStringLiteral("year")).toInt();
        const QJsonArray arr = o.value(QStringLiteral("tracks")).toArray();
        for (const QJsonValue& v : arr) a.tracks.append(Track::fromJson(v.toObject()));
        return a;
    }
};

struct Playlist {
    QString       id;
    QString       name;
    QString       owner;
    Source        source = Source::Local;
    QUrl          coverUrl;
    QList<Track>  tracks;

    QJsonObject toJson() const
    {
        QJsonArray arr;
        for (const Track& t : tracks) arr.append(t.toJson());
        return QJsonObject{
            {QStringLiteral("id"), id},
            {QStringLiteral("name"), name},
            {QStringLiteral("owner"), owner},
            {QStringLiteral("source"), sourceToString(source)},
            {QStringLiteral("coverUrl"), coverUrl.toString()},
            {QStringLiteral("tracks"), arr},
        };
    }

    static Playlist fromJson(const QJsonObject& o)
    {
        Playlist p;
        p.id       = o.value(QStringLiteral("id")).toString();
        p.name     = o.value(QStringLiteral("name")).toString();
        p.owner    = o.value(QStringLiteral("owner")).toString();
        p.source   = sourceFromString(o.value(QStringLiteral("source")).toString());
        p.coverUrl = QUrl(o.value(QStringLiteral("coverUrl")).toString());
        const QJsonArray arr = o.value(QStringLiteral("tracks")).toArray();
        for (const QJsonValue& v : arr) p.tracks.append(Track::fromJson(v.toObject()));
        return p;
    }
};

// Result of one aggregated search across all providers.
struct SearchResults {
    QString          query;
    QList<Track>     tracks;
    QList<Album>     albums;
    QList<Playlist>  playlists;
    QList<Artist>    artists;
};

} // namespace audcalc

Q_DECLARE_METATYPE(audcalc::Track)
Q_DECLARE_METATYPE(audcalc::Album)
Q_DECLARE_METATYPE(audcalc::Playlist)
Q_DECLARE_METATYPE(audcalc::Artist)
Q_DECLARE_METATYPE(audcalc::SearchResults)
