package com.anat0le.screenon.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class KeepScreenOnSessionTest {
    private fun KeepScreenOnSession.tapReady() = onTileTapped(
        isLocked = false,
        notificationReady = true,
        overlayReady = true,
    )

    private fun KeepScreenOnSession.tapWithoutNotification() = onTileTapped(
        isLocked = false,
        notificationReady = false,
        overlayReady = true,
    )

    private fun KeepScreenOnSession.tapWithoutOverlay() = onTileTapped(
        isLocked = false,
        notificationReady = true,
        overlayReady = false,
    )

    private fun KeepScreenOnSession.tapWithoutPermissions() = onTileTapped(
        isLocked = false,
        notificationReady = false,
        overlayReady = false,
    )

    private fun KeepScreenOnSession.tapLocked(
        notificationReady: Boolean = true,
        overlayReady: Boolean = true,
    ) = onTileTapped(
        isLocked = true,
        notificationReady = notificationReady,
        overlayReady = overlayReady,
    )

    private fun KeepScreenOnSession.unlockSuccess(
        notificationReady: Boolean = true,
        overlayReady: Boolean = true,
    ) = onUnlockResult(
        success = true,
        notificationReady = notificationReady,
        overlayReady = overlayReady,
    )

    private fun KeepScreenOnSession.unlockCancelled() = onUnlockResult(
        success = false,
        notificationReady = true,
        overlayReady = true,
    )

    @Test
    fun `new session starts inactive without side effects`() {
        val session = KeepScreenOnSession()

        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `unlocked tap with permissions starts keep awake`() {
        val session = KeepScreenOnSession()

        val effect = session.tapReady()

        assertEquals(Effect.StartKeepAwake, effect)
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `tap while active stops keep awake`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        val effect = session.tapReady()

        assertEquals(Effect.StopKeepAwake, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `tap while active stops even when permissions were revoked`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        val effect = session.tapWithoutPermissions()

        assertEquals(Effect.StopKeepAwake, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `inactive tap without notification permission opens permission page`() {
        val session = KeepScreenOnSession()

        val effect = session.tapWithoutNotification()

        assertEquals(Effect.OpenPermissionPage, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `inactive tap without overlay permission opens permission page`() {
        val session = KeepScreenOnSession()

        val effect = session.tapWithoutOverlay()

        assertEquals(Effect.OpenPermissionPage, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `inactive tap without any permission does not start`() {
        val session = KeepScreenOnSession()

        val effect = session.tapWithoutPermissions()

        assertEquals(Effect.OpenPermissionPage, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `locked tap requests unlock and keeps state unchanged`() {
        val session = KeepScreenOnSession()
        session.tapReady()
        assertEquals(SessionState.Active, session.state)

        val effect = session.tapLocked()

        assertEquals(Effect.RequestUnlock, effect)
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `locked tap while inactive requests unlock without starting`() {
        val session = KeepScreenOnSession()

        val effect = session.tapLocked()

        assertEquals(Effect.RequestUnlock, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `locked tap without permissions requests unlock only`() {
        val session = KeepScreenOnSession()

        val effect = session.tapLocked(notificationReady = false, overlayReady = false)

        assertEquals(Effect.RequestUnlock, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `unlock result without pending request has no side effect`() {
        val session = KeepScreenOnSession()

        val effect = session.unlockSuccess()

        assertEquals(Effect.None, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `unlock cancellation without pending request has no side effect`() {
        val session = KeepScreenOnSession()

        val effect = session.unlockCancelled()

        assertEquals(Effect.None, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `locked tap while inactive records start intent and pending taps are ignored`() {
        val session = KeepScreenOnSession()

        assertEquals(Effect.RequestUnlock, session.tapLocked())
        assertEquals(SessionState.Inactive, session.state)

        assertEquals(Effect.None, session.tapLocked())
        assertEquals(Effect.None, session.tapReady())
        assertEquals(Effect.None, session.tapWithoutPermissions())
        assertEquals(SessionState.Inactive, session.state)

        assertEquals(Effect.StartKeepAwake, session.unlockSuccess())
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `locked tap while active records stop intent and pending taps are ignored`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        assertEquals(Effect.RequestUnlock, session.tapLocked())
        assertEquals(SessionState.Active, session.state)

        assertEquals(Effect.None, session.tapLocked())
        assertEquals(Effect.None, session.tapReady())
        assertEquals(SessionState.Active, session.state)

        assertEquals(Effect.StopKeepAwake, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `pending start unlock succeeds and starts when permissions are ready`() {
        val session = KeepScreenOnSession()
        session.tapLocked()

        val effect = session.unlockSuccess()

        assertEquals(Effect.StartKeepAwake, effect)
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `pending start unlock succeeds when permissions were missing at tap time`() {
        val session = KeepScreenOnSession()
        session.tapLocked(notificationReady = false, overlayReady = false)

        val effect = session.unlockSuccess()

        assertEquals(Effect.StartKeepAwake, effect)
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `pending start unlock with notification revoked opens permission page`() {
        val session = KeepScreenOnSession()
        session.tapLocked()

        val effect = session.unlockSuccess(notificationReady = false, overlayReady = true)

        assertEquals(Effect.OpenPermissionPage, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `pending start unlock with overlay revoked opens permission page`() {
        val session = KeepScreenOnSession()
        session.tapLocked()

        val effect = session.unlockSuccess(notificationReady = true, overlayReady = false)

        assertEquals(Effect.OpenPermissionPage, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `pending start unlock with all permissions revoked opens permission page`() {
        val session = KeepScreenOnSession()
        session.tapLocked()

        val effect = session.unlockSuccess(notificationReady = false, overlayReady = false)

        assertEquals(Effect.OpenPermissionPage, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `pending start unlock cancellation keeps inactive and clears pending`() {
        val session = KeepScreenOnSession()
        session.tapLocked()

        val effect = session.unlockCancelled()

        assertEquals(Effect.None, effect)
        assertEquals(SessionState.Inactive, session.state)

        // 迟到的成功结果不得再触发启动。
        assertEquals(Effect.None, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)

        // 取消后新的普通点击仍可正常开启。
        assertEquals(Effect.StartKeepAwake, session.tapReady())
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `pending stop unlock succeeds and stops without checking permissions`() {
        val session = KeepScreenOnSession()
        session.tapReady()
        session.tapLocked()

        val effect = session.unlockSuccess(notificationReady = false, overlayReady = false)

        assertEquals(Effect.StopKeepAwake, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `locked tap while active requests unlock even when permissions were revoked`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        assertEquals(
            Effect.RequestUnlock,
            session.tapLocked(notificationReady = false, overlayReady = false),
        )
        assertEquals(SessionState.Active, session.state)

        assertEquals(Effect.StopKeepAwake, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `pending stop unlock cancellation keeps active and clears pending`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        assertEquals(Effect.RequestUnlock, session.tapLocked())
        assertEquals(Effect.None, session.unlockCancelled())
        assertEquals(SessionState.Active, session.state)

        // 迟到的成功结果不得再触发停止。
        assertEquals(Effect.None, session.unlockSuccess())
        assertEquals(SessionState.Active, session.state)

        // 取消后再次锁屏点击可以重新发起解锁并完成停止。
        assertEquals(Effect.RequestUnlock, session.tapLocked())
        assertEquals(Effect.StopKeepAwake, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `repeated unlock success does not repeat side effects`() {
        val session = KeepScreenOnSession()
        session.tapLocked()

        assertEquals(Effect.StartKeepAwake, session.unlockSuccess())
        assertEquals(SessionState.Active, session.state)
        assertEquals(Effect.None, session.unlockSuccess())
        assertEquals(Effect.None, session.unlockCancelled())
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `repeated stop unlock success does not repeat side effects`() {
        val session = KeepScreenOnSession()
        session.tapReady()
        session.tapLocked()

        assertEquals(Effect.StopKeepAwake, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)
        assertEquals(Effect.None, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `screen off while active stops keep awake and becomes inactive`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        val effect = session.onScreenOff()

        assertEquals(Effect.StopKeepAwake, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `screen off while inactive has no side effect`() {
        val session = KeepScreenOnSession()

        val effect = session.onScreenOff()

        assertEquals(Effect.None, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `repeated screen off events do not repeat side effects`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        assertEquals(Effect.StopKeepAwake, session.onScreenOff())
        assertEquals(Effect.None, session.onScreenOff())
        assertEquals(Effect.None, session.onScreenOff())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `screen off while pending active clears pending and stops`() {
        val session = KeepScreenOnSession()
        session.tapReady()
        session.tapLocked()

        assertEquals(Effect.StopKeepAwake, session.onScreenOff())
        assertEquals(SessionState.Inactive, session.state)

        assertEquals(Effect.None, session.unlockSuccess())
        assertEquals(Effect.None, session.unlockCancelled())
        assertEquals(SessionState.Inactive, session.state)
        assertEquals(Effect.None, session.onScreenOff())
    }

    @Test
    fun `screen off while pending inactive clears pending without side effects`() {
        val session = KeepScreenOnSession()
        session.tapLocked()

        assertEquals(Effect.None, session.onScreenOff())
        assertEquals(SessionState.Inactive, session.state)

        // 熄屏清除待解锁请求后，迟到的结果不得启动常亮。
        assertEquals(Effect.None, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)

        // 清理后仍有正常的普通点击路径。
        assertEquals(Effect.StartKeepAwake, session.tapReady())
        assertEquals(SessionState.Active, session.state)
    }

    @Test
    fun `activation failure while active rolls back and cleans up`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        val effect = session.onActivationFailed()

        assertEquals(Effect.StopKeepAwake, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `repeated activation failures do not repeat side effects`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        assertEquals(Effect.StopKeepAwake, session.onActivationFailed())
        assertEquals(Effect.None, session.onActivationFailed())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `activation failure while inactive is ignored`() {
        val session = KeepScreenOnSession()

        val effect = session.onActivationFailed()

        assertEquals(Effect.None, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `activation failure clears pending unlock while active`() {
        val session = KeepScreenOnSession()
        session.tapReady()
        session.tapLocked()

        assertEquals(Effect.StopKeepAwake, session.onActivationFailed())
        assertEquals(SessionState.Inactive, session.state)
        assertEquals(Effect.None, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `activation failure clears pending unlock while inactive`() {
        val session = KeepScreenOnSession()
        session.tapLocked()

        assertEquals(Effect.None, session.onActivationFailed())
        assertEquals(SessionState.Inactive, session.state)
        assertEquals(Effect.None, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `service destruction while active resets session`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        val effect = session.onServiceDestroyed()

        assertEquals(Effect.StopKeepAwake, effect)
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `repeated service destruction does not repeat side effects`() {
        val session = KeepScreenOnSession()
        session.tapReady()

        assertEquals(Effect.StopKeepAwake, session.onServiceDestroyed())
        assertEquals(Effect.None, session.onServiceDestroyed())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `service destruction clears pending unlock while active`() {
        val session = KeepScreenOnSession()
        session.tapReady()
        session.tapLocked()

        assertEquals(Effect.StopKeepAwake, session.onServiceDestroyed())
        assertEquals(SessionState.Inactive, session.state)
        assertEquals(Effect.None, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `service destruction clears pending unlock while inactive`() {
        val session = KeepScreenOnSession()
        session.tapLocked()

        assertEquals(Effect.None, session.onServiceDestroyed())
        assertEquals(SessionState.Inactive, session.state)
        assertEquals(Effect.None, session.unlockSuccess())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `full activate screen off activate cycle can repeat`() {
        val session = KeepScreenOnSession()

        assertEquals(Effect.StartKeepAwake, session.tapReady())
        assertEquals(SessionState.Active, session.state)

        assertEquals(Effect.StopKeepAwake, session.onScreenOff())
        assertEquals(SessionState.Inactive, session.state)

        assertEquals(Effect.StartKeepAwake, session.tapReady())
        assertEquals(SessionState.Active, session.state)

        assertEquals(Effect.StopKeepAwake, session.tapReady())
        assertEquals(SessionState.Inactive, session.state)

        assertEquals(Effect.StartKeepAwake, session.tapReady())
        assertEquals(SessionState.Active, session.state)

        assertEquals(Effect.StopKeepAwake, session.onScreenOff())
        assertEquals(SessionState.Inactive, session.state)
    }

    @Test
    fun `new instance does not inherit active state`() {
        val first = KeepScreenOnSession()
        assertEquals(Effect.StartKeepAwake, first.tapReady())
        assertEquals(SessionState.Active, first.state)

        val second = KeepScreenOnSession()

        assertEquals(SessionState.Inactive, second.state)
        assertEquals(Effect.None, second.onScreenOff())
    }

    @Test
    fun `permission page effect is a stable singleton`() {
        val session = KeepScreenOnSession()

        assertSame(Effect.OpenPermissionPage, session.tapWithoutPermissions())
    }
}
