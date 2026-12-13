package com.enrp.game.data.acs

import com.enrp.game.EntitySnaps
import com.enrp.game.SnapShot
import com.enrp.game.core.Samp
import com.enrp.game.gui.donate.Donate
import com.enrp.game.gui.donate.DonateItem
import com.enrp.game.gui.treasure.TreasureItem
import com.enrp.game.data.Rare
import com.enrp.game.data.skins.Skins
import com.enrp.game.data.vehicles.Vehicles

object Accessories {

    fun getPriceLc(modelId: Int) : Int {
        return list[modelId]?.priceLc ?: 0
    }

    fun getSnap(modelId: Int): SnapShot {
        val acs = list[modelId]
        if(acs == null)
            return SnapShot(EntitySnaps.OBJECT, 18631, 0.0f, 0.0f,0.0f, 0.0f, 0.0f, 0.0f)

        return SnapShot(
            EntitySnaps.OBJECT,
            modelId,
            acs.rotX, acs.rotY, acs.rotZ,
            acs.offsetX, acs.offsetY, acs.offsetZ
        )
    }

    fun createDonateItem(modelId: Int): DonateItem {
        return DonateItem(getName(modelId), Donate.CATEGORY_ACS, getPriceLc(modelId), modelId, getSnap(modelId))
    }

    fun createTreasureItem(acsId: Int): TreasureItem {
        val acs = list[acsId]

        if(acs == null)
            return TreasureItem(0, "pizda", 0)

        return TreasureItem(
            SnapShot(
                EntitySnaps.OBJECT,
                acsId,
                acs.rotX, acs.rotY, acs.rotZ,
                acs.offsetX, acs.offsetY, acs.offsetZ
            ),
            acs.name,
            acs.rare
        )
    }

    fun getPriceRub(modelId: Int) : Int {
        return list[modelId]?.priceRub ?: 0
    }

    fun getRare(modelId: Int) : Int {
        return if((list[modelId]?.rare ?: 0) == Rare.NONE)
            Rare.getRareFromPrice(getPriceLc(modelId))
        else {
            list[modelId]?.rare ?: 0
        }
    }

    fun getName(modelId: Int) : String {
        return list[modelId]?.name ?: "Invalid Id"
    }

    val list = hashMapOf(
        5767 to Accesory("Raven", 500000, 500, Rare.NONE, 0.0f, 180.0f, 70.0f, 0.0f, 0.2f, 0.0f),
        5770 to Accesory("Pumpkin", 500000, 500, Rare.NONE, 0.0f, 180.0f, 70.0f, 0.0f, 0.2f, 0.0f),
        5778 to Accesory("Hyena mask", 500000, 50),
        5768 to Accesory("Rodent mask", 500000, 50),
        5769 to Accesory("Smiley mask", 500000, 50, Rare.NONE, 0.0f, 180.0f, 90.0f, 0.0f, 0.0f, 0.0f),
        5809 to Accesory("Deer mask", 500000, 50),
        5811 to Accesory("Bear mask", 500000, 500, Rare.NONE, 0.0f, 180.0f, 70.0f, 0.0f, 0.7f, 0.07f),
        5869 to Accesory("Boar mask", 500000, 50),
        5873 to Accesory("Paper bag mask", 500000, 500, Rare.NONE, 0.0f, 180.0f, 70.0f, 0.0f, 0.0f, 0.0f),
        5874 to Accesory("Humanoid", 700000, 700, Rare.NONE, 0.0f, 180.0f, 70.0f, 0.0f, 0.2f, 0.0f),
        5916 to Accesory("Doggo", 500000, 500, Rare.NONE, 0.0f, 180.0f, 70.0f, 0.0f, 0.8f, 0.1f),
        5918 to Accesory("Skateboard", 1000000, 100, Rare.NONE, 0.0f, 180.0f, 70.0f, 0.0f, 0.8f, 0.1f),
        6605 to Accesory("Yellow Nike backpack", 750000, 75),
        17976 to Accesory("Purple PUMA backpack", 650000, 65),
        10971 to Accesory("Grey wide mask", 40000, 4),
        10973 to Accesory("Cloth mask", 40000, 4, Rare.NONE, 7.0f, 180.0f, 90.0f, 0.0f, 0.0f, -1.0f),
        10974 to Accesory("Mask", 40000, 4, Rare.NONE, 0.0f, 180.0f, 90.0f, 0.0f, 0.0f, -0.91f),
        10976 to Accesory("Kabuki mask", 120000, 4, Rare.NONE, 0.0f, 180.0f, 90.0f, -0.05f, 0.0f, -1.0f),
        10977 to Accesory("Paintball mask", 70000, 7, Rare.NONE, 0.07f, 180.0f, 90.0f, 0.0f, 0.0f, -0.1f),
        10978 to Accesory("Green mask 2", 90000, 9),
        10979 to Accesory("Mortal Kombat mask", 150000, 15, Rare.NONE, 0.00f, 180.0f, 90.0f, 0.02f, 0.0f, -1.0f),
        10980 to Accesory("Respirator", 70000, 7, Rare.NONE, 0.0f, 180.0f, 90.0f, 0.0f, 0.0f, -1.0f),
        10981 to Accesory("White mask", 40000, 4, 0),
        10982 to Accesory("Payday mask", 200000, 20, Rare.NONE, 0.0f, 180.0f, 90.0f, 0.10f, 0.3f, -1.0f),
        10998 to Accesory("Azure cap", 60000, 6, Rare.NONE, -175.0f, 0.0f, -55.0f, 0.0f, 0.0f, 0.0f),
        10999 to Accesory("Brown cap", 60000, 6),
        11000 to Accesory("Green cap", 60000, 6),
        11001 to Accesory("Camo cap", 60000, 6),
        11002 to Accesory("White Adidas backpack", 250000, 25),
        11003 to Accesory("Red Adidas backpack", 280000, 28),
        11004 to Accesory("Red Louis Vuitton backpack", 280000, 28),
        11005 to Accesory("Green Louis Vuitton backpack", 280000, 28),
        11006 to Accesory("Azure backpack with roses", 300000, 30),
        11007 to Accesory("Black backpack with roses", 320000, 32),
        17995 to Accesory("Black backpack", 420000, 42),
        17571 to Accesory("Red backpack", 350000, 35),
        6603 to Accesory("Blue backpack", 350000, 35),
        6602 to Accesory("Pink backpack", 350000, 35),
        14011 to Accesory("Rich bag", 600000, 60),
        14037 to Accesory("Louis bag", 600000, 60),
        14283 to Accesory("Skate", 1000000, 1000, Rare.NONE, 50.0f, 180.0f, 70.0f, 0.0f, 0.1f, -0.05f),
        17598 to Accesory("Tony Hawk skateboard", 1000000, 100),
        6159 to Accesory("Classic skateboard", 600000, 60),
        17570 to Accesory("Hoopla skateboard", 1000000, 100),
        17451 to Accesory("Rise & Shine skateboard", 1000000, 100),
        14289 to Accesory("Thor's hammer", 2500000, 2500, Rare.NONE, 90.0f, 180.0f, 0.0f, 0.0f, 0.0f, 0.0f),
        14393 to Accesory("Staff", 1500000, 1500, Rare.NONE, 230.0f, 180.0f, 250.0f, 0.0f, 0.1f, 0.0f),
        14394 to Accesory("Pickaxe", 1500000, 1500),
        16757 to Accesory("Guitar", 500000, 50, Rare.NONE, -180.0f, -310.0f, 84.0f, 0.0f, 0.0f, 0.0f),
        17445 to Accesory("Black guitar", 500000, 50, Rare.NONE, -180.0f, -310.0f, 84.0f, 0.0f, 0.0f, 0.0f),
        17444 to Accesory("Brown guitar", 500000, 50, Rare.NONE, -180.0f, -310.0f, 84.0f, 0.0f, 0.0f, 0.0f),
        16794 to Accesory("Azure-pink bag", 600000, 60, Rare.NONE, 9.0f, -178.0f, -48.0f, 0.0f, 0.0f, -0.03f),
        16803 to Accesory("Pink leopard bag", 600000, 60, Rare.NONE, 9.0f, -178.0f, -48.0f, 0.0f, 0.0f, -0.03f),
        16804 to Accesory("Blue-pink bag", 600000, 60, Rare.NONE, 9.0f, -178.0f, -48.0f, 0.0f, 0.0f, -0.03f),
        16805 to Accesory("Red-blue bag", 600000, 60, Rare.NONE, 9.0f, -178.0f, -48.0f, 0.0f, 0.0f, -0.03f),
        16807 to Accesory("Red-black bag", 600000, 60, Rare.NONE, 9.0f, -178.0f, -48.0f, 0.0f, 0.0f, -0.03f),
        16808 to Accesory("Blue-black bag", 600000, 60, Rare.NONE, 9.0f, -178.0f, -48.0f, 0.0f, 0.0f, -0.03f),
        16810 to Accesory("Green-blue bag", 600000, 60, Rare.NONE, 9.0f, -178.0f, -48.0f, 0.0f, 0.0f, -0.03f),
        16819 to Accesory("Yellow-red bag", 600000, 60, Rare.NONE, 9.0f, -178.0f, -48.0f, 0.0f, 0.0f, -0.03f),
        16831 to Accesory("Black bag", 600000, 60, Rare.NONE, 9.0f, -178.0f, -48.0f, 0.0f, 0.0f, -0.03f),
        17991 to Accesory("Green handbag", 600000, 60, Rare.NONE, 0.0f, 150.0f, 58.0f, 0.0f, 0.0f, 0.0f),
        17443 to Accesory("Red handbag", 600000, 60, Rare.NONE, 0.0f, 150.0f, 58.0f, 0.0f, 0.0f, 0.0f),
        17442 to Accesory("Orange handbag", 600000, 60, Rare.NONE, 0.0f, 150.0f, 58.0f, 0.0f, 0.0f, 0.0f),
        6009 to Accesory("Pink handbag", 600000, 60, Rare.NONE, 0.0f, 150.0f, 58.0f, 0.0f, 0.0f, 0.0f),
        6608 to Accesory("Black handbag", 600000, 60, Rare.NONE, 0.0f, 150.0f, 58.0f, 0.0f, 0.0f, 0.0f),
        6607 to Accesory("Blue handbag", 600000, 60, Rare.NONE, 0.0f, 150.0f, 58.0f, 0.0f, 0.0f, 0.0f),
        6606 to Accesory("White handbag", 600000, 60, Rare.NONE, 0.0f, 150.0f, 58.0f, 0.0f, 0.0f, 0.0f),
        6604 to Accesory("Sunglasses 3", 90000, 9, Rare.NONE, 4.0f, 84.0f, 0.0f, 0.0f, 0.0f, -0.09f),
        17979 to Accesory("Wings", 5000000, 5000, Rare.NONE, -35.0f, 63.0f, 15.0f, 0.0f, 0.0f, -0.26f),
        17992 to Accesory("Black glasses", 90000, 9, Rare.NONE, 4.0f, 84.0f, 0.0f, 0.0f, 0.0f, -0.09f),
        6012 to Accesory("Metal detector", 200000, 20),
        17581 to Accesory("JBL speaker", 2000000, 200, Rare.NONE, 0.0f, 160.0f, 0.0f, 0.0f, 0.0f, 0.0f),
        6013 to Accesory("Sunglasses", 90000, 9, Rare.NONE, 4.0f, 84.0f, 0.0f, 0.0f, 0.0f, -0.09f),
        6010 to Accesory("Sunglasses 2", 90000, 9, Rare.NONE, 4.0f, 84.0f, 0.0f, 0.0f, 0.0f, -0.09f),
        6075  to Accesory("Divine halo", 5_000_000, 5_000, Rare.LEGENDARY),
        5872  to Accesory("Gingerbread", 1_000_000, 1_000, Rare.LEGENDARY, 0.0f, 180.0f, 90.0f, 0.0f, 0.0f, 0.0f),

        //magicstore only?
        17342  to Accesory("Infernal", 999999999, 999999999, Rare.LEGENDARY, 180.0f, 0.0f, -115.0f, 0.0f, 3.7f, 0.0f),
        17346  to Accesory("Sylph", 999999999, 999999999, Rare.LEGENDARY, 180.0f, 0.0f, -90.0f, 0.052f, 3.5f, 0.0f),
        17350  to Accesory("Sulimo's trident", 999999999, 999999999, Rare.LEGENDARY),
        17351  to Accesory("Balanar's scythe", 999999999, 999999999, Rare.LEGENDARY),
        16849  to Accesory("Captain America's shield", 999999999, 999999999, Rare.LEGENDARY, -90.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f),
        16583  to Accesory("Etrigan's axe", 999999999, 999999999, Rare.LEGENDARY),
        17359  to Accesory("Sauron's sword", 999999999, 999999999, Rare.LEGENDARY)
    )
}