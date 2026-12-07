#include "engine/MpvVideoWidget.hpp"

#include <QGuiApplication>
#include <QMetaObject>
#include <QOpenGLContext>
#include <QOpenGLFunctions>

#include <algorithm>
#include <vector>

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
    const QPointer<MpvVideoWidget> guard(self);
    QMetaObject::invokeMethod(self, [guard]() {
        if (guard) {
            guard->update();
        }
    }, Qt::QueuedConnection);
}

void MpvVideoWidget::initializeGL()
{
    if (m_render || !m_engine || !m_engine->isValid()) {
        return;
    }

    mpv_opengl_init_params glInit{};
    glInit.get_proc_address = &MpvVideoWidget::getProcAddress;
    glInit.get_proc_address_ctx = this;

    std::vector<mpv_render_param> params;
    params.push_back({MPV_RENDER_PARAM_API_TYPE, const_cast<char*>(MPV_RENDER_API_TYPE_OPENGL)});
    params.push_back({MPV_RENDER_PARAM_OPENGL_INIT_PARAMS, &glInit});

#if defined(Q_OS_LINUX) && QT_VERSION >= QT_VERSION_CHECK(6, 5, 0)
    if (auto* wl = qGuiApp->nativeInterface<QNativeInterface::QWaylandApplication>()) {
        if (void* display = wl->display()) {
            params.push_back({MPV_RENDER_PARAM_WL_DISPLAY, display});
        }
    } else if (auto* x11 = qGuiApp->nativeInterface<QNativeInterface::QX11Application>()) {
        if (void* display = x11->display()) {
            params.push_back({MPV_RENDER_PARAM_X11_DISPLAY, display});
        }
    }
#endif

    params.push_back({MPV_RENDER_PARAM_INVALID, nullptr});

    const int rc = mpv_render_context_create(&m_render, m_engine->handle(), params.data());
    if (rc < 0) {
        m_render = nullptr;
        const QString err = QStringLiteral("Could not create libmpv OpenGL render context: %1")
                                .arg(QString::fromUtf8(mpv_error_string(rc)));
        qWarning("audcalc: %s", qPrintable(err));
        emit renderError(err);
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
    QOpenGLFunctions* f = context() ? context()->functions() : nullptr;
    const GLuint fboId = defaultFramebufferObject();
    if (f) {
        f->glBindFramebuffer(GL_FRAMEBUFFER, fboId);
    }

    if (!m_render) {
        if (f) {
            f->glClearColor(0.f, 0.f, 0.f, 1.f);
            f->glClear(GL_COLOR_BUFFER_BIT);
        }
        return;
    }

    mpv_render_context_update(m_render);

    const qreal dpr = devicePixelRatioF();
    mpv_opengl_fbo fbo{};
    fbo.fbo = static_cast<int>(fboId);
    fbo.w = std::max(1, qRound(static_cast<qreal>(width()) * dpr));
    fbo.h = std::max(1, qRound(static_cast<qreal>(height()) * dpr));
    fbo.internal_format = 0;

    int flipY = 1;
    mpv_render_param params[] = {
        {MPV_RENDER_PARAM_OPENGL_FBO, &fbo},
        {MPV_RENDER_PARAM_FLIP_Y, &flipY},
        {MPV_RENDER_PARAM_INVALID, nullptr},
    };
    const int rc = mpv_render_context_render(m_render, params);
    if (rc < 0) {
        qWarning("audcalc: mpv_render_context_render failed: %s", mpv_error_string(rc));
    }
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
