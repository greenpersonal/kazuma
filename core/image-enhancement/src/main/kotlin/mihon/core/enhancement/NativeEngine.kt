package mihon.core.enhancement

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.system.Os

internal object NativeEngine {

    init {
        // OpenMP aborts the process if it starts again after Android changed which cores the app may use, unless it
        // leaves the choice of cores alone. Read once, when the library loads.
        Os.setenv("KMP_AFFINITY", "disabled", true)
        System.loadLibrary("image_enhancement")
    }

    external fun load(assets: AssetManager, gpu: Boolean)

    external fun unload()

    /** Stops run number [run], and any before it. */
    external fun cancel(run: Int)

    external fun run(run: Int, input: Bitmap, output: Bitmap, step: Int): Boolean
}
