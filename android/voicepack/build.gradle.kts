plugins {
    alias(libs.plugins.android.asset.pack)
}

assetPack {
    packName.set("voicepack")
    dynamicDelivery {
        deliveryType.set("on-demand")
    }
}
