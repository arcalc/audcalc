#include "engine/MpvVideoWidget.hpp"

#include <QMetaObject>
#include <QOpenGLContext>
#include <QOpenGLFunctions>

#include <mpv/render_gl.h>

#include "engine/MpvEngine.hpp"

namespace audcalc {

MpvVideoWidget::MpvVideoWidget(MpvEngine* engine, QWidget* parent)
    : QOpenGLWidget(parent)
    , m_engine(engine)
{
    setMinimumSize(320, 180);
    if (engine) {
        connect(engine, &MpvEngine::aboutToDestroy, this, &MpvVideoWidget::releaseRenderContext);
    }
}

MpvVideoWidget::~MpvVideoWidget()
{
    releaseRenderContext();
    if (m_engine) {
        m_engine->setVideoSurfaceVisible(false);
    }
}

void MpvVideoWidget::releaseRenderContext()
{
    if (!m_render) {
        return;
    }
    makeCurrent();
    mpv_render_context_set_update_callback(m_render, nullptr, nullptr);
    mpv_render_context_free(m_render);
    m_render = nullptr;
    doneCurrent();
    if (m_engine) {
        m_engine->setRenderContextReady(false);
    }
}

void* MpvVideoWidget::getProcAddress(void* ctx, const char* name)
{
    Q_UNUSED(ctx)
    QOpenGLContext* gl = QOpenGLContext::currentContext();
    if (!gl) {
        return nullptr;
    }
    return reinterpret_cast<void*>(gl->getProcAddress(QByteArray(name)));
}

void MpvVideoWidget::onMpvUpdate(void* ctx)
{
    auto* self = static_cast<MpvVideoWidget*>(ctx);
    QMetaObject::invokeMethod(self, [self]() { self->update(); }, Qt::QueuedConnection);
}

void MpvVideoWidget::initializeGL()
{
    if (m_render || !m_engine || !m_engine->isValid()) {
        return;
    }

    mpv_opengl_init_params glInit{};
    glInit.get_proc_address = &MpvVideoWidget::getProcAddress;
    glInit.get_proc_address_ctx = this;

    mpv_render_param params[] = {
        {MPV_RENDER_PARAM_API_TYPE, const_cast<char*>(MPV_RENDER_API_TYPE_OPENGL)},
        {MPV_RENDER_PARAM_OPENGL_INIT_PARAMS, &glInit},
        {MPV_RENDER_PARAM_INVALID, nullptr},
    };

    if (mpv_render_context_create(&m_render, m_engine->handle(), params) < 0) {
        m_render = nullptr;
        qWarning("audcalc: could not create the libmpv render context");
        return;
    }
    mpv_render_context_set_update_callback(m_render, &MpvVideoWidget::onMpvUpdate, this);
    m_engine->setRenderContextReady(true);
}

void MpvVideoWidget::resizeGL(int, int)
{
}

void MpvVideoWidget::paintGL()
{
    if (!m_render) {
        QOpenGLFunctions* f = context()->functions();
        f->glClearColor(0.f, 0.f, 0.f, 1.f);
        f->glClear(GL_COLOR_BUFFER_BIT);
        return;
    }

    mpv_render_context_update(m_render);

    mpv_opengl_fbo fbo{};
    fbo.fbo = static_cast<int>(defaultFramebufferObject());
    fbo.w = qRound(static_cast<qreal>(width()) * devicePixelRatioF());
    fbo.h = qRound(static_cast<qreal>(height()) * devicePixelRatioF());
    fbo.internal_format = 0;

    int flipY = 1;
    mpv_render_param params[] = {
        {MPV_RENDER_PARAM_OPENGL_FBO, &fbo},
        {MPV_RENDER_PARAM_FLIP_Y, &flipY},
        {MPV_RENDER_PARAM_INVALID, nullptr},
    };
    mpv_render_context_render(m_render, params);
}

void MpvVideoWidget::showEvent(QShowEvent* event)
{
    QOpenGLWidget::showEvent(event);
    if (m_engine) {
        m_engine->setVideoSurfaceVisible(true);
    }
}

void MpvVideoWidget::hideEvent(QHideEvent* event)
{
    QOpenGLWidget::hideEvent(event);
    if (m_engine) {
        m_engine->setVideoSurfaceVisible(false);
    }
}

} // namespace audcalc
