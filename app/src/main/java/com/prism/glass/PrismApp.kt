package com.prism.glass

import android.app.Application
import com.prism.glass.engine.Engine

class PrismApp : Application() {
    override fun onCreate() {
        super.onCreate()
        engine = Engine(this)
    }

    companion object {
        var engine: Engine? = null
    }
}
