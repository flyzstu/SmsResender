package com.example.smsforwarder.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.FilterAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.smsforwarder.di.AppContainer
import com.example.smsforwarder.ui.home.HomeScreen
import com.example.smsforwarder.ui.rules.RulesScreen
import com.example.smsforwarder.ui.settings.SettingsScreen

/** 各页面共用的 ViewModel 工厂（配合手动 DI） */
class VmFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when (modelClass) {
        com.example.smsforwarder.ui.home.HomeViewModel::class.java ->
            com.example.smsforwarder.ui.home.HomeViewModel(container) as T
        com.example.smsforwarder.ui.rules.RulesViewModel::class.java ->
            com.example.smsforwarder.ui.rules.RulesViewModel(container) as T
        com.example.smsforwarder.ui.settings.SettingsViewModel::class.java ->
            com.example.smsforwarder.ui.settings.SettingsViewModel(container) as T
        else -> throw IllegalArgumentException("Unknown ViewModel: $modelClass")
    }
}

private data class BottomItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val bottomItems = listOf(
    BottomItem("messages", "消息", Icons.Filled.Email, Icons.Outlined.Email),
    BottomItem("rules", "规则", Icons.Filled.FilterAlt, Icons.Outlined.FilterAlt),
    BottomItem("settings", "设置", Icons.Filled.Settings, Icons.Outlined.Settings),
)

@Composable
fun SmsApp(container: AppContainer) {
    val navController = rememberNavController()
    val factory = remember { VmFactory(container) }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                bottomItems.forEach { item ->
                    NavigationBarItem(
                        selected = currentRoute == item.route,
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
                                imageVector = if (currentRoute == item.route) item.selectedIcon else item.unselectedIcon,
                                contentDescription = item.label,
                            )
                        },
                        label = { Text(item.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "messages",
            modifier = Modifier.padding(padding),
        ) {
            composable("messages") { HomeScreen(factory) }
            composable("rules") { RulesScreen(factory) }
            composable("settings") { SettingsScreen(factory) }
        }
    }
}
