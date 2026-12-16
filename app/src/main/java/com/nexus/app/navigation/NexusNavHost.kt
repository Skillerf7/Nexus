package com.nexus.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DeviceHub
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Task
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nexus.ui.theme.NexusCyan

data class BottomNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val bottomNavItems = listOf(
    BottomNavItem(Routes.DASHBOARD, "Dashboard", Icons.Default.Dashboard),
    BottomNavItem(Routes.ASSISTANT, "Assistant", Icons.Default.AutoAwesome),
    BottomNavItem(Routes.DEVICE, "Device", Icons.Default.DeviceHub),
    BottomNavItem(Routes.PROJECTS, "Projects", Icons.Default.Work),
    BottomNavItem(Routes.SETTINGS, "Settings", Icons.Default.Settings)
)

@Composable
fun NexusNavHost(startRoute: String = Routes.DASHBOARD, assistantAutoListen: Boolean = false) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp
            ) {
                bottomNavItems.forEach { item ->
                    val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(item.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label
                            )
                        },
                        label = { Text(item.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = NexusCyan,
                            selectedTextColor = NexusCyan,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startRoute,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.DASHBOARD) {
                com.nexus.app.ui.dashboard.DashboardScreen(
                    onNavigate = { route ->
                        navController.navigate(route) { launchSingleTop = true }
                    }
                )
            }
            composable(Routes.ASSISTANT) {
                com.nexus.app.ui.assistant.AssistantScreen(autoListen = assistantAutoListen)
            }
            composable(Routes.DEVICE) {
                com.nexus.app.ui.device.DeviceScreen()
            }
            composable(Routes.AUTOMATION) {
                PlaceholderScreen(
                    title = "Automation",
                    subtitle = "Workflow-Engine\nWird in Phase 6 implementiert."
                )
            }
            composable(Routes.KNOWLEDGE) {
                com.nexus.app.ui.knowledge.KnowledgeScreen()
            }
            composable(Routes.PROJECTS) {
                com.nexus.app.ui.projects.ProjectsScreen()
            }
            composable(Routes.FILES) {
                PlaceholderScreen(
                    title = "File Intelligence",
                    subtitle = "Dateiindex, Duplikate, Analyse\nWird in Phase 7 implementiert."
                )
            }
            composable(Routes.CLOTHING) {
                com.nexus.app.ui.clothing.ClothingScreen()
            }
            composable(Routes.NETWORK) {
                com.nexus.app.ui.network.NetworkScreen()
            }
            composable(Routes.SETTINGS) {
                com.nexus.app.ui.settings.SettingsScreen()
            }
            composable(Routes.COMMUNICATION) {
                com.nexus.app.ui.communication.CommunicationScreen()
            }
            composable(Routes.MUSIC) {
                // Musik über Agent-Tool music.*; Screen nutzt denselben Status-Pfad
                com.nexus.app.ui.communication.CommunicationScreen()
            }
        }
    }
}

@Composable
private fun PlaceholderScreen(
    title: String,
    subtitle: String
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp, start = 32.dp, end = 32.dp)
            )
        }
    }
}
