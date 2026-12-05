#pragma once

#include <QList>
#include <QString>

#include "core/Track.hpp"

namespace audcalc::filter {

// True if a result title should be hidden by the smart filter:
//  - any title containing the word "music" in many languages, unless it also says
//    "without music" / "no music" (e.g. بدون موسيقى, acapella, vocals only);
//  - any title containing mahraganat or mawwal words (مهرجان, مواويل, mahragan, ...).
bool shouldHide(const QString& title);

// Applies the filter when it is enabled in the settings.
QList<Track> apply(const QList<Track>& tracks);

} // namespace audcalc::filter
