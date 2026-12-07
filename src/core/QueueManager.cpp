#include "core/QueueManager.hpp"

#include <algorithm>

#include <QRandomGenerator>

#include "core/DatabaseManager.hpp"

namespace audcalc {

QueueManager::QueueManager(QObject* parent)
    : QObject(parent)
{
    m_saveTimer.setSingleShot(true);
    m_saveTimer.setInterval(400);
    connect(&m_saveTimer, &QTimer::timeout, this, &QueueManager::save);
}

Track QueueManager::currentTrack() const
{
    if (m_current >= 0 && m_current < count()) {
        return m_tracks.at(m_current);
    }
    return Track();
}

void QueueManager::scheduleSave()
{
    m_saveTimer.start();
}

void QueueManager::structureChanged(bool clearHistory)
{
    if (clearHistory) {
        m_back.clear();
    }
    emit queueChanged();
    scheduleSave();
}

void QueueManager::add(const Track& track)
{
    if (!track.isValid()) {
        return;
    }
    m_tracks.append(track);
    m_played.append(false);
    structureChanged(false);
}

void QueueManager::addMany(const QList<Track>& tracks)
{
    bool any = false;
    for (const Track& t : tracks) {
        if (t.isValid()) {
            m_tracks.append(t);
            m_played.append(false);
            any = true;
        }
    }
    if (any) {
        structureChanged(false);
    }
}

void QueueManager::insert(int index, const Track& track)
{
    if (!track.isValid()) {
        return;
    }
    const int pos = std::clamp(index, 0, count());
    m_tracks.insert(pos, track);
    m_played.insert(pos, false);
    const bool shifted = m_current >= 0 && pos <= m_current;
    if (shifted) {
        ++m_current;
    }
    structureChanged(true);
    if (shifted) {
        emit currentIndexChanged(m_current);
    }
}

void QueueManager::remove(int index)
{
    if (index < 0 || index >= count()) {
        return;
    }
    m_tracks.removeAt(index);
    m_played.removeAt(index);

    bool currentMoved = false;
    if (index < m_current) {
        --m_current;
        currentMoved = true;
    } else if (index == m_current) {
        m_resumeAfter = index;   // the entry that followed the removed one plays next
        m_current = -1;
        currentMoved = true;
    }
    structureChanged(true);
    if (currentMoved) {
        emit currentIndexChanged(m_current);
    }
}

void QueueManager::move(int from, int to)
{
    if (from < 0 || from >= count() || to < 0 || to >= count() || from == to) {
        return;
    }
    m_tracks.move(from, to);
    m_played.move(from, to);

    int newCurrent = m_current;
    if (m_current == from) {
        newCurrent = to;
    } else if (from < m_current && to >= m_current) {
        newCurrent = m_current - 1;
    } else if (from > m_current && to <= m_current) {
        newCurrent = m_current + 1;
    }
    const bool changed = newCurrent != m_current;
    m_current = newCurrent;
    structureChanged(true);
    if (changed) {
        emit currentIndexChanged(m_current);
    }
}

void QueueManager::clear()
{
    if (m_tracks.isEmpty() && m_current == -1) {
        return;
    }
    m_tracks.clear();
    m_played.clear();
    m_current = -1;
    m_resumeAfter = 0;
    structureChanged(true);
    emit currentIndexChanged(-1);
}

void QueueManager::setCurrentIndex(int index, bool recordHistory)
{
    if (index < 0 || index >= count()) {
        return;
    }
    if (recordHistory && m_current >= 0 && m_current != index) {
        m_back.append(m_current);
        if (m_back.size() > 200) {
            m_back.removeFirst();
        }
    }
    m_current = index;
    m_played[index] = true;
    emit currentIndexChanged(index);
    scheduleSave();
}

int QueueManager::nextIndex(bool userInitiated) const
{
    const int n = count();
    if (n == 0) {
        return -1;
    }
    if (m_repeat == RepeatMode::One && !userInitiated && m_current >= 0) {
        return m_current;
    }

    if (m_shuffle) {
        QList<int> pool;
        for (int i = 0; i < n; ++i) {
            if (i != m_current && !m_played.at(i)) {
                pool.append(i);
            }
        }
        if (pool.isEmpty() && (m_repeat == RepeatMode::All || userInitiated)) {
            for (int i = 0; i < n; ++i) {
                if (i != m_current) {
                    pool.append(i);
                }
            }
        }
        if (pool.isEmpty()) {
            if (n == 1 && (m_repeat == RepeatMode::All || userInitiated)) {
                return 0;
            }
            return -1;
        }
        return pool.at(static_cast<int>(QRandomGenerator::global()->bounded(static_cast<quint32>(pool.size()))));
    }

    if (m_current < 0) {
        return m_resumeAfter < n ? m_resumeAfter : 0;
    }
    if (m_current + 1 < n) {
        return m_current + 1;
    }
    return m_repeat == RepeatMode::All ? 0 : -1;
}

int QueueManager::takePrevious()
{
    const int n = count();
    if (n == 0) {
        return -1;
    }
    if (m_shuffle) {
        while (!m_back.isEmpty()) {
            const int idx = m_back.takeLast();
            if (idx >= 0 && idx < n && idx != m_current) {
                return idx;
            }
        }
        return -1;
    }
    if (m_current > 0) {
        return m_current - 1;
    }
    if (m_current == 0 && m_repeat == RepeatMode::All) {
        return n - 1;
    }
    return -1;
}

void QueueManager::setShuffle(bool enabled)
{
    if (m_shuffle == enabled) {
        return;
    }
    m_shuffle = enabled;
    for (int i = 0; i < m_played.size(); ++i) {
        m_played[i] = (i == m_current);
    }
    m_back.clear();
    emit shuffleChanged(enabled);
}

void QueueManager::setRepeatMode(RepeatMode mode)
{
    if (m_repeat == mode) {
        return;
    }
    m_repeat = mode;
    emit repeatModeChanged(mode);
}

void QueueManager::save()
{
    DatabaseManager::instance().saveQueue(m_tracks, m_current);
}

void QueueManager::restore()
{
    int current = -1;
    const QList<Track> stored = DatabaseManager::instance().loadQueue(&current);
    m_tracks = stored;
    m_played = QList<bool>(stored.size(), false);
    m_current = (current >= 0 && current < stored.size()) ? current : -1;
    m_resumeAfter = 0;
    m_back.clear();
    emit queueChanged();
    emit currentIndexChanged(m_current);
}

void QueueManager::playNext(const Track& track)
{
    if (!track.isValid()) {
        return;
    }
    const int at = m_current >= 0 ? m_current + 1 : 0;
    insert(at, track);
}

} // namespace audcalc
