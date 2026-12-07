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
    QStringLiteral("Vocal / Speech Clarity"),
    QStringLiteral("Bass Boost"),
    QStringLiteral("Acoustic"),
    QStringLiteral("Treble Boost"),
    QStringLiteral("Custom"),
};

QList<double> gainsForPreset(const QString& name)
{
    if (name == QLatin1String("Vocal / Speech Clarity")) {
        return {-2.0, -1.5, -1.0, 1.0, 3.5, 4.5, 4.0, 2.5, 1.0, 0.0};
    }
    if (name == QLatin1String("Bass Boost")) {
        return {6.0, 5.0, 4.0, 2.5, 1.0, 0.0, 0.0, 0.0, 0.5, 1.0};
    }
    if (name == QLatin1String("Acoustic")) {
        return {3.0, 2.5, 1.5, 0.5, 1.5, 1.0, 2.0, 3.0, 3.5, 2.0};
    }
    if (name == QLatin1String("Treble Boost")) {
        return {0.0, 0.0, 0.0, 0.0, 0.5, 1.5, 3.0, 4.5, 5.5, 6.0};
    }
    return QList<double>(10, 0.0);
}

} // namespace

EqualizerDialog::EqualizerDialog(MpvEngine* engine, QWidget* parent)
    : QDialog(parent)
    , m_engine(engine)
{
    setWindowTitle(i18n("Graphic Equalizer"));
    resize(660, 360);

    const ConfigManager& cfg = ConfigManager::instance();
    m_initialPreset = cfg.eqPreset();
    m_initialGains = cfg.eqGains();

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
        "31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"
    };

    auto* bandsRow = new QHBoxLayout;
    bandsRow->setSpacing(10);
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

    auto* buttons = new QDialogButtonBox(QDialogButtonBox::Ok | QDialogButtonBox::Cancel, this);
    root->addWidget(buttons);

    setSliders(m_initialGains);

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
        c.save();
        accept();
    });
    connect(buttons, &QDialogButtonBox::rejected, this, &QDialog::reject);
    connect(this, &QDialog::finished, this, [this](int result) {
        if (result != QDialog::Accepted && m_engine) {
            m_engine->setEqualizer(m_initialGains);
        }
    });
}

void EqualizerDialog::setSliders(const QList<double>& gains)
{
    m_updating = true;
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

void EqualizerDialog::updateLabels()
{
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
    setSliders(gains);
    if (m_engine) {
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
        m_engine->setEqualizer(currentGains());
    }
}

} // namespace audcalc
