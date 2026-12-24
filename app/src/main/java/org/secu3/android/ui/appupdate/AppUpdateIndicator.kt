package org.secu3.android.ui.appupdate

import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import org.secu3.android.R

@Composable
internal fun AppUpdateIndicator(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier.testTag("update-indicator")) {
        BadgedBox(badge = { Badge() }) {
            Icon(painterResource(R.drawable.ic_download), stringResource(R.string.app_update_available))
        }
    }
}
