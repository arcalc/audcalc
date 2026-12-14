#include "ui/EqualizerDialog.hpp"

#include <QComboBox>
#include <QDialogButtonBox>
#include <QHBoxLayout>
#include <QLabel>
#include <QPushButton>
#include <QSignalBlocker>
#include <QSlider>
#include <QVBoxLayout>

#include <algorithm>
#include <cmath>

#include "core/ConfigManager.hpp"
#include "core/Translator.hpp"
#include "engine/MpvEngine.hpp"

namespace audcalc {

namespace {

const QStringList kPresets = {
    QStringLiteral("Flat"),
    QStringLiteral("Bass Boost"),
    QStringLiteral("Vocal Clarity"),
    QStringLiteral("Rock"),
    QStringLiteral("Pop"),
    QStringLiteral("Classical"),
    QStringLiteral("Night Mode"),
    QStringLiteral("Custom"),
};

QList<double> gainsForPreset(const QString& name)
{
    if (name == QLatin1String("Bass Boost")) {
        return {6.0, 5.0, 4.0, 2.5, 1.0, 0.0, 0.0, 0.0, 0.5, 1.0};
    }
    if (name == QLatin1String("Vocal Clarity")) {
        return {-2.0, -1.5, -1.0, 1.0, 3.5, 4.5, 4.0, 2.5, 1.0, 0.0};
    }
    if (name == QLatin1String("Rock")) {
        return {4.5, 3.5, 1.5, -1.0, -1.5, 0.5, 2.5, 4.0, 4.5, 4.0};
    }
    if (name == QLatin1String("Pop")) {
        return {-1.0, 1.5, 3.5, 4.0, 2.5, 0.0, -1.0, -1.0, 1.5, 2.5};
    }
    if (name == QLatin1String("Classical")) {
        return {3.5, 2.5, 1.5, 0.5, -0.5, 0.0, 1.5, 2.5, 3.5, 3.0};
    }
    if (name == QLatin1String("Night Mode")) {
        return {-3.0, -2.0, 0.0, 1.5, 2.5, 2.5, 1.5, 0.0, -2.0, -3.5};
    }
    return QList<double>(10, 0.0);
}

} // namespace

EqualizerDialog::EqualizerDialog(MpvEngine* engine, QWidget* parent)
    : QDialog(parent)
    , m_engine(engine)
{
    setWindowTitle(i18n("Graphic Equalizer"));
    resize(720, 380);

    const ConfigManager& cfg = ConfigManager::instance();
    m_initialPreset = cfg.eqPreset();
    m_initialGains = cfg.eqGains();
    m_initialPreamp = cfg.eqPreamp();

    auto* root = new QVBoxLayout(this);
    root->setSpacing(12);

    auto* topRow = new QHBoxLayout;
    auto* presetLabel = new QLabel(i18n("Preset:"), this);
    m_preset = new QComboBox(this);
    for (const QString& p : kPresets) {
        m_preset->addItem(i18n(p.toUtf8().constData()), p);
    }
    const int idx = m_preset->findData(m_initialPreset);
    m_preset->setCurrentIndex(idx >= 0 ? idx : 0);

    auto* resetBtn = new QPushButton(i18n("Reset"), this);
    topRow->addWidget(presetLabel);
    topRow->addWidget(m_preset, 1);
    topRow->addWidget(resetBtn);
    root->addLayout(topRow);

    static const char* kBandLabels[10] = {
        "32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"
    };

    auto* bandsRow = new QHBoxLayout;
    bandsRow->setSpacing(10);

    // Preamp column
    {
        auto* col = new QVBoxLayout;
        col->setSpacing(4);
        m_preampValue = new QLabel(QStringLiteral("0.0"), this);
        m_preampValue->setAlignment(Qt::AlignCenter);
        m_preampValue->setMinimumWidth(46);
        m_preampSlider = new QSlider(Qt::Vertical, this);
        m_preampSlider->setRange(-120, 120);
        m_preampSlider->setSingleStep(5);
        m_preampSlider->setPageStep(10);
        m_preampSlider->setTickPosition(QSlider::TicksBothSides);
        m_preampSlider->setTickInterval(30);
        auto* lbl = new QLabel(i18n("Preamp"), this);
        lbl->setAlignment(Qt::AlignCenter);
        lbl->setObjectName(QStringLiteral("sectionLabel"));
        col->addWidget(m_preampValue);
        col->addWidget(m_preampSlider, 1, Qt::AlignHCenter);
        col->addWidget(lbl);
        bandsRow->addLayout(col);
        bandsRow->addSpacing(8);
        connect(m_preampSlider, &QSlider::valueChanged, this, [this]() { onSliderChanged(); });
    }

    for (int i = 0; i < 10; ++i) {
        auto* col = new QVBoxLayout;
        col->setSpacing(4);
        auto* val = new QLabel(QStringLiteral("0.0"), this);
        val->setAlignment(Qt::AlignCenter);
        val->setMinimumWidth(42);
        auto* slider = new QSlider(Qt::Vertical, this);
        slider->setRange(-120, 120);
        slider->setSingleStep(5);
        slider->setPageStep(10);
        slider->setTickPosition(QSlider::TicksBothSides);
        slider->setTickInterval(30);
        auto* freq = new QLabel(QString::fromLatin1(kBandLabels[i]), this);
        freq->setAlignment(Qt::AlignCenter);
        freq->setObjectName(QStringLiteral("statusLabel"));

        col->addWidget(val);
        col->addWidget(slider, 1, Qt::AlignHCenter);
        col->addWidget(freq);
        bandsRow->addLayout(col);

        m_sliders.append(slider);
        m_valueLabels.append(val);
        connect(slider, &QSlider::valueChanged, this, [this]() { onSliderChanged(); });
    }
    root->addLayout(bandsRow, 1);

    auto* fxRow = new QHBoxLayout;
    fxRow->setSpacing(12);
    auto makeKnob = [&](const QString& title, int val, QSlider** out) {
        auto* box = new QVBoxLayout;
        auto* lbl = new QLabel(QStringLiteral("%1: %2%").arg(title).arg(val), this);
        auto* sl = new QSlider(Qt::Horizontal, this);
        sl->setRange(0, 100);
        sl->setValue(val);
        connect(sl, &QSlider::valueChanged, this, [lbl, title](int v) {
            lbl->setText(QStringLiteral("%1: %2%").arg(title).arg(v));
        });
        box->addWidget(lbl);
        box->addWidget(sl);
        *out = sl;
        fxRow->addLayout(box, 1);
    };
    makeKnob(i18n("Bass Boost"), cfg.bassBoost(), &m_bassSlider);
    makeKnob(i18n("Treble Boost"), cfg.trebleBoost(), &m_trebleSlider);
    makeKnob(i18n("Volume Booster"), cfg.volumeBoost(), &m_volBoostSlider);

    auto* natBox = new QVBoxLayout;
    natBox->addWidget(new QLabel(i18n("Nature Sounds (Non-Musical)"), this));
    m_natureCombo = new QComboBox(this);
    m_natureCombo->addItem(i18n("Off"), QStringLiteral("off"));
    m_natureCombo->addItem(i18n("Rain"), QStringLiteral("rain"));
    m_natureCombo->addItem(i18n("Wind"), QStringLiteral("wind"));
    m_natureCombo->addItem(i18n("Birds"), QStringLiteral("birds"));
    m_natureCombo->addItem(i18n("Night Crickets"), QStringLiteral("crickets"));
    const int nIdx = m_natureCombo->findData(cfg.natureSound());
    m_natureCombo->setCurrentIndex(nIdx >= 0 ? nIdx : 0);
    natBox->addWidget(m_natureCombo);
    fxRow->addLayout(natBox, 1);
    root->addLayout(fxRow);

    auto* buttons = new QDialogButtonBox(QDialogButtonBox::Ok | QDialogButtonBox::Cancel, this);
    root->addWidget(buttons);

    setSliders(m_initialGains, m_initialPreamp);

    connect(m_preset, &QComboBox::currentIndexChanged, this, [this](int index) {
        if (m_updating || index < 0) {
            return;
        }
        applyPreset(m_preset->itemData(index).toString());
    });
    connect(resetBtn, &QPushButton::clicked, this, [this]() {
        const QSignalBlocker blocker(m_preset);
        m_preset->setCurrentIndex(0);
        applyPreset(QStringLiteral("Flat"));
    });
    connect(buttons, &QDialogButtonBox::accepted, this, [this]() {
        ConfigManager& c = ConfigManager::instance();
        c.setEqPreset(m_preset->currentData().toString());
        c.setEqGains(currentGains());
        c.setEqPreamp(currentPreamp());
        c.setBassBoost(m_bassSlider->value());
        c.setTrebleBoost(m_trebleSlider->value());
        c.setVolumeBoost(m_volBoostSlider->value());
        c.setNatureSound(m_natureCombo->currentData().toString());
        c.save();
        accept();
    });
    connect(buttons, &QDialogButtonBox::rejected, this, &QDialog::reject);
    connect(this, &QDialog::finished, this, [this](int result) {
        if (result != QDialog::Accepted && m_engine) {
            m_engine->setEqPreamp(m_initialPreamp);
            m_engine->setEqualizer(m_initialGains);
        }
    });
}

void EqualizerDialog::setSliders(const QList<double>& gains, double preamp)
{
    m_updating = true;
    m_preampSlider->setValue(qRound(preamp * 10.0));
    for (int i = 0; i < m_sliders.size(); ++i) {
        const double g = i < gains.size() ? gains.at(i) : 0.0;
        m_sliders.at(i)->setValue(qRound(g * 10.0));
    }
    m_updating = false;
    updateLabels();
}

QList<double> EqualizerDialog::currentGains() const
{
    QList<double> out;
    out.reserve(m_sliders.size());
    for (const QSlider* s : m_sliders) {
        out.append(static_cast<double>(s->value()) / 10.0);
    }
    return out;
}

double EqualizerDialog::currentPreamp() const
{
    return static_cast<double>(m_preampSlider->value()) / 10.0;
}

void EqualizerDialog::updateLabels()
{
    const double pre = currentPreamp();
    m_preampValue->setText((pre > 0.05 ? QStringLiteral("+") : QString()) + QString::number(pre, 'f', 1));
    for (int i = 0; i < m_sliders.size() && i < m_valueLabels.size(); ++i) {
        const double g = static_cast<double>(m_sliders.at(i)->value()) / 10.0;
        m_valueLabels.at(i)->setText((g > 0.05 ? QStringLiteral("+") : QString())
                                     + QString::number(g, 'f', 1));
    }
}

void EqualizerDialog::applyPreset(const QString& name)
{
    if (name == QLatin1String("Custom")) {
        return;
    }
    const QList<double> gains = gainsForPreset(name);
    setSliders(gains, 0.0);
    if (m_engine) {
        m_engine->setEqPreamp(0.0);
        m_engine->setEqualizer(gains);
    }
}

void EqualizerDialog::onSliderChanged()
{
    if (m_updating) {
        return;
    }
    updateLabels();
    {
        const QSignalBlocker blocker(m_preset);
        const int customIdx = m_preset->findData(QStringLiteral("Custom"));
        if (customIdx >= 0) {
            m_preset->setCurrentIndex(customIdx);
        }
    }
    if (m_engine) {
        m_engine->setEqPreamp(currentPreamp());
        m_engine->setEqualizer(currentGains());
    }
}

} // namespace audcalc
