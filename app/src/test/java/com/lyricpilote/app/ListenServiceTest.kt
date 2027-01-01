package com.lyricpilote.app

import android.content.pm.ServiceInfo
import com.lyricpilote.app.listen.ListenService
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Un type effacé en route vaut un refus d'Android 14 et plus : rien ne démarre. */
@RunWith(RobolectricTestRunner::class)
class ListenServiceTest {
    private fun type() = Robolectric.buildService(ListenService::class.java).create().startCommand(0, 1).get().foregroundServiceType
    @Test @Config(sdk = [35]) fun `Android 15 recoit le traitement media`() = assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING, type())
    @Test @Config(sdk = [34]) fun `Android 14 recoit la synchronisation`() = assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, type())
}
