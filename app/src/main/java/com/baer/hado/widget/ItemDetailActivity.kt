package com.baer.hado.widget

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity

/**
 * Former item detail popup. Kept so pending intents created by older widget renders still work:
 * it forwards its extras to [ItemEditorActivity] in edit mode and closes.
 */
class ItemDetailActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val extras = intent.extras
        val forward = Intent(this, ItemEditorActivity::class.java).apply {
            if (extras != null) putExtras(extras)
            putExtra(ItemEditorActivity.EXTRA_MODE, ItemEditorActivity.MODE_EDIT)
            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        startActivity(forward)
        finish()
    }
}
