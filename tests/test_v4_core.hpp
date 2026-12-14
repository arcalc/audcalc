#pragma once

#include <QObject>

class TestV4Core : public QObject {
    Q_OBJECT

private slots:
    void testSourceRoundTrip();
    void testSuggestionsParsingAndShuffle();
    void testArchiveOrgSearchAndMetadataParsing();
    void testQuranAudioProvider114Surahs();
    void testDatabaseStatsAndAbLoop();
};
