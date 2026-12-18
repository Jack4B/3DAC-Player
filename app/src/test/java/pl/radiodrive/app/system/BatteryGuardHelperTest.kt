package pl.radiodrive.app.system

import org.junit.Assert.assertEquals
import org.junit.Test

class BatteryGuardHelperTest {

    @Test
    fun detectsXiaomiSubBrands() {
        assertEquals(DeviceBrand.XIAOMI, BatteryGuardHelper.detectBrand("Xiaomi", "Redmi"))
        assertEquals(DeviceBrand.XIAOMI, BatteryGuardHelper.detectBrand("Xiaomi", "POCO"))
    }

    @Test
    fun detectsRealmeAndOppoFamily() {
        assertEquals(DeviceBrand.REALME_OPPO, BatteryGuardHelper.detectBrand("realme", "realme"))
        assertEquals(DeviceBrand.REALME_OPPO, BatteryGuardHelper.detectBrand("OPPO", "OPPO"))
        assertEquals(DeviceBrand.REALME_OPPO, BatteryGuardHelper.detectBrand("OnePlus", "OnePlus"))
    }

    @Test
    fun detectsSamsungAndGeneric() {
        assertEquals(DeviceBrand.SAMSUNG, BatteryGuardHelper.detectBrand("samsung", "samsung"))
        assertEquals(DeviceBrand.GENERIC, BatteryGuardHelper.detectBrand("Google", "google"))
    }
}
