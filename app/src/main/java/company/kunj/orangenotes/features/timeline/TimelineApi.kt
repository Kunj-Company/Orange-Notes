package company.kunj.orangenotes.features.timeline

import androidx.compose.runtime.Composable
import company.kunj.orangenotes.nav.Navigator

/** Timeline of everything over time (notes created/edited, versions, reminders, attachments, daily notes). */
@Composable fun TimelineScreen(nav: Navigator) = TimelineImpl(nav)
