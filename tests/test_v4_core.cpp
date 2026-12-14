#include "test_v4_core.hpp"

#include <QtTest/QtTest>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include "core/Track.hpp"
#include "providers/ArchiveOrgProvider.hpp"
#include "providers/QuranAudioProvider.hpp"
#include "providers/SuggestionsManager.hpp"

using namespace audcalc;

void TestV4Core::testSourceRoundTrip()
{
    const QList<Source> sources = {
        Source::YouTube, Source::YouTubeMusic, Source::SoundCloud, Source::Spotify,
        Source::ArchiveOrg, Source::MP3Quran, Source::QuranicAudio, Source::Islamway,
        Source::CustomRepo, Source::Local
    };
    for (Source s : sources) {
        const QString str = sourceToString(s);
        QCOMPARE(sourceFromString(str), s);
    }
}

void TestV4Core::testSuggestionsParsingAndShuffle()
{
    const QByteArray sample = R"({
        "version": "4.0.0",
        "mandatory_sync": true,
        "playlists": [
            {
                "id": "PLywzwjEKA0dLL51jgl9YBkKcQ26s-Jyfu",
                "title": "Curated Quran",
                "url": "https://youtube.com/playlist?list=PLywzwjEKA0dLL51jgl9YBkKcQ26s-Jyfu",
                "source": "youtube"
            }
        ],
        "items": [
            {"id": "q1", "source": "mp3quran", "title": "Al-Kahf", "artist": "Minshawi", "webUrl": "https://server10.mp3quran.net/minsh/018.mp3"},
            {"id": "q2", "source": "mp3quran", "title": "Al-Baqarah", "artist": "Husary", "webUrl": "https://server13.mp3quran.net/husr/002.mp3"}
        ]
    })";
    const SuggestionBundle bundle = SuggestionsManager::parseSuggestionsJson(sample);
    QCOMPARE(bundle.playlists.size(), 1);
    QCOMPARE(bundle.items.size(), 2);
    QCOMPARE(bundle.items.at(0).source, Source::MP3Quran);
    QCOMPARE(bundle.items.at(1).artist, QStringLiteral("Husary"));
}

void TestV4Core::testArchiveOrgSearchAndMetadataParsing()
{
    const QByteArray searchJson = R"({
        "response": {
            "docs": [
                {
                    "identifier": "husary_128kbps",
                    "title": "Al-Husary Complete Quran",
                    "creator": "Mahmoud Khalil Al-Husary",
                    "collection": ["opensource_audio"]
                }
            ]
        }
    })";
    const QList<Track> tracks = ArchiveOrgProvider::parseSearchJson(searchJson);
    QCOMPARE(tracks.size(), 1);
    QCOMPARE(tracks.first().source, Source::ArchiveOrg);
    QCOMPARE(tracks.first().id, QStringLiteral("husary_128kbps"));

    const QByteArray metaJson = R"({
        "files": [
            {"name": "001.mp3", "length": "42.5"},
            {"name": "001.flac", "length": "42.5"}
        ]
    })";
    qint64 durMs = 0;
    const QUrl bestUrl = ArchiveOrgProvider::pickBestAudioUrl(metaJson, QStringLiteral("husary_128kbps"), QStringLiteral("any"), &durMs);
    QCOMPARE(bestUrl.toString(), QStringLiteral("https://archive.org/download/husary_128kbps/001.flac"));
    QCOMPARE(durMs, 42500);
}

void TestV4Core::testQuranAudioProvider114Surahs()
{
    QuranAudioProvider provider;
    QVERIFY(!provider.reciters().isEmpty());
    const auto warsh = provider.searchReciters(QString(), QStringLiteral("Warsh"));
    QVERIFY(!warsh.isEmpty());
    const QList<Track> surahs = QuranAudioProvider::surahTracksForReciter(warsh.first());
    QCOMPARE(surahs.size(), 114);
    QVERIFY(surahs.first().webUrl.toString().endsWith(QStringLiteral("001.mp3")));
    QVERIFY(surahs.last().webUrl.toString().endsWith(QStringLiteral("114.mp3")));
}

void TestV4Core::testDatabaseStatsAndAbLoop()
{
    DatabaseManager& db = DatabaseManager::instance();
    QVERIFY(db.open());

    Track t;
    t.id = QStringLiteral("test_v4_track");
    t.source = Source::ArchiveOrg;
    t.title = QStringLiteral("Test Audio");
    t.artist = QStringLiteral("Test Artist");
    t.durationMs = 120000;

    db.recordPlayStats(t, 60000);
    const auto top = db.mostPlayed(10);
    QVERIFY(!top.isEmpty());

    db.saveAbLoop(t.uid(), 10000, 45000, QStringLiteral("Verse 1-5"));
    const auto loop = db.getAbLoop(t.uid());
    QVERIFY(loop.has_value());
    QCOMPARE(loop->startMs, 10000);
    QCOMPARE(loop->endMs, 45000);
    db.deleteAbLoop(t.uid());
    QVERIFY(!db.getAbLoop(t.uid()).has_value());
}

QTEST_MAIN(TestV4Core)
