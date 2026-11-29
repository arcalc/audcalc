#pragma once

#include <QSet>
#include <QString>

#include "core/Track.hpp"

namespace audcalc::matcher {

// Lower-cased words of a title/artist with bracketed parts and filler words
// ("official", "video", "lyrics", ...) removed.
QSet<QString> tokens(const QString& text);

// 0..1 likelihood that `candidate` is the same recording as `target`, from
// normalized title similarity, artist overlap and duration proximity.
double score(const Track& target, const Track& candidate);

// Key used to drop duplicate results across sources.
QString dedupeKey(const Track& track);

// "artist - title" without bracketed suffixes, for searching other services.
QString searchQuery(const Track& track);

} // namespace audcalc::matcher
