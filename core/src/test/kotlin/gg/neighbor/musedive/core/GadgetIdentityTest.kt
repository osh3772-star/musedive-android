// Copyright 2026 notef
// SPDX-License-Identifier: Apache-2.0

package gg.neighbor.musedive.core

import kotlin.test.Test
import kotlin.test.assertEquals

class GadgetIdentityTest {
    @Test
    fun museListsThePhoneUnderTheAndroidName() {
        assertEquals("MuseDive KR", GadgetIdentity.DISPLAY_NAME)
    }
}
