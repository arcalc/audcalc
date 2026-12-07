#pragma once

#include <QList>
#include <QObject>
#include <QTimer>

#include "core/Track.hpp"

namespace audcalc {

enum class RepeatMode { Off, One, All };

// Ordered, mixed-source play queue with shuffle and repeat. Persisted
// automatically through DatabaseManager (saved_queue).
class QueueManager : public QObject {
    Q_OBJECT

public:
    explicit QueueManager(QObject* parent = nullptr);

    const QList<Track>& tracks() const { return m_tracks; }
    int count() const { return static_cast<int>(m_tracks.size()); }
    int currentIndex() const { return m_current; }
    Track currentTrack() const;
    bool isEmpty() const { return m_tracks.isEmpty(); }

    bool shuffleEnabled() const { return m_shuffle; }
    RepeatMode repeatMode() const { return m_repeat; }

    void add(const Track& track);
    void addMany(const QList<Track>& tracks);
    void insert(int index, const Track& track);
    void playNext(const Track& track);
    void remove(int index);
    void move(int from, int to);
    void clear();

    // Marks an entry as the current one (the caller starts playback).
    void setCurrentIndex(int index, bool recordHistory = true);

    // Index that should play next, or -1. userInitiated is true for the Next button.
    int nextIndex(bool userInitiated) const;
    // Pops the shuffle history (or steps back in list order). Returns -1 if none.
    int takePrevious();

    void setShuffle(bool enabled);
    void setRepeatMode(RepeatMode mode);

    void save();
    void restore();

signals:
    void queueChanged();
    void currentIndexChanged(int index);
    void shuffleChanged(bool enabled);
    void repeatModeChanged(audcalc::RepeatMode mode);

private:
    void structureChanged(bool clearHistory);
    void scheduleSave();

    QList<Track> m_tracks;
    QList<bool>  m_played;
    QList<int>   m_back;
    int          m_current = -1;
    int          m_resumeAfter = 0;
    bool         m_shuffle = false;
    RepeatMode   m_repeat = RepeatMode::Off;
    QTimer       m_saveTimer;
};

} // namespace audcalc
