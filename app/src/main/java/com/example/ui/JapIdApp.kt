package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.JapBadge
import com.example.ui.components.JapIdLogoMark
import com.example.ui.components.VaultLockScreen
import com.example.ui.screens.CredentialsScreen
import com.example.ui.screens.DeveloperPortalScreen
import com.example.ui.screens.DomainsScreen
import com.example.ui.screens.IdentityScreen
import com.example.ui.screens.JapMailScreen
import com.example.ui.screens.JapVerifyScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.SecurityCenterScreen
import com.example.ui.theme.JapBorder
import com.example.ui.theme.JapEmerald
import com.example.ui.theme.JapIdTheme
import com.example.ui.theme.JapObsidian
import com.example.ui.theme.JapRed
import com.example.ui.theme.JapSurface
import com.example.ui.theme.JapSurfaceAlt
import com.example.ui.theme.JapSurfaceElevated
import com.example.ui.theme.JapTextPrimary
import com.example.ui.theme.JapTextSecondary
import com.example.viewmodel.JapIdViewModel

object JapRoutes {
    const val OVERVIEW = "overview"
    const val IDENTITY = "identity"
    const val DOMAINS = "domains"
    const val MAIL = "mail"
    const val SECURITY = "security"
    const val CREDENTIALS = "credentials"
    const val VERIFY = "verify"
    const val DEVELOPERS = "developers"
}

private data class NavDest(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

private val PRIMARY_DESTINATIONS = listOf(
    NavDest(JapRoutes.OVERVIEW, "Overview", Icons.Rounded.Home, "nav_overview"),
    NavDest(JapRoutes.IDENTITY, "Identity", Icons.Rounded.Key, "nav_identity"),
    NavDest(JapRoutes.DOMAINS, ".jap", Icons.Rounded.Dns, "nav_domains"),
    NavDest(JapRoutes.MAIL, "Mail", Icons.Rounded.AlternateEmail, "nav_mail"),
    NavDest(JapRoutes.SECURITY, "Security", Icons.Rounded.Security, "nav_security")
)

private val SECONDARY_DESTINATIONS = listOf(
    NavDest(JapRoutes.CREDENTIALS, "Credentials", Icons.Rounded.Badge, "nav_credentials"),
    NavDest(JapRoutes.VERIFY, "Jap Verify", Icons.Rounded.VerifiedUser, "nav_verify"),
    NavDest(JapRoutes.DEVELOPERS, "Developers", Icons.Rounded.Code, "nav_developers")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JapIdApp(
    activity: FragmentActivity?,
    viewModel: JapIdViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    JapIdTheme(identityAccentColor = state.resolvedTheme.accentColor) {
        if (state.isLoading) {
            Box(
                modifier = Modifier.fillMaxSize().background(JapObsidian),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = state.resolvedTheme.accentColor)
            }
            return@JapIdTheme
        }

        val lockedEnv = state.encryptedVault
        if (state.isVaultLocked && lockedEnv != null) {
            VaultLockScreen(
                envelope = lockedEnv,
                isBiometricHardwareAvailable = state.isBiometricHardwareAvailable,
                unlockError = state.vaultUnlockError,
                activity = activity,
                onUnlockWithBiometric = viewModel::unlockVaultWithBiometric,
                onUnlockWithPasscode = viewModel::unlockVaultWithPasscode,
                onResetVault = viewModel::resetEncryptedVaultAndStartFresh
            )
            return@JapIdTheme
        }

        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: JapRoutes.OVERVIEW
        var domainsInitialTab by remember { mutableIntStateOf(0) }
        val accent = state.resolvedTheme.accentColor

        fun navigateTo(route: String) {
            viewModel.touchActivity()
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(JapObsidian)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            viewModel.touchActivity()
                        }
                    }
                }
        ) {
            val useRail = maxWidth >= 680.dp

            Scaffold(
                containerColor = JapObsidian,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    Column(modifier = Modifier.background(JapSurface)) {
                        TopAppBar(
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = JapSurface,
                                titleContentColor = JapTextPrimary
                            ),
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    JapIdLogoMark(size = 30.dp, accentColor = accent)
                                    Column {
                                        Text("JAP ID", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = state.identity?.japHandle
                                                ?: state.identity?.checksumAddress?.let { "${it.take(8)}...${it.takeLast(4)}" }
                                                ?: "Polygon · 137",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accent
                                        )
                                    }
                                }
                            },
                            actions = {
                                JapBadge(text = "POLYGON · 137", color = JapEmerald)
                                Spacer(Modifier.width(4.dp))
                                if (state.encryptedVault != null) {
                                    IconButton(
                                        onClick = { viewModel.lockVaultNow() },
                                        modifier = Modifier.testTag("topbar_lock_vault_button")
                                    ) {
                                        Icon(
                                            Icons.Rounded.Lock,
                                            contentDescription = "Lock Identity Vault",
                                            tint = accent
                                        )
                                    }
                                }
                            }
                        )

                        // Quick Strip for Credentials, Jap Verify & Developer Portal
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(JapSurfaceAlt)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SECONDARY_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                FilterChip(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    leadingIcon = {
                                        Icon(dest.icon, null, Modifier.size(16.dp))
                                    },
                                    label = { Text(dest.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent.copy(alpha = 0.2f),
                                        selectedLabelColor = accent,
                                        selectedLeadingIconColor = accent
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                },
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = JapSurface,
                            contentColor = JapTextPrimary
                        ) {
                            PRIMARY_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    icon = {
                                        if (dest.route == JapRoutes.MAIL && state.unreadMailCount > 0) {
                                            BadgedBox(badge = { Badge { Text("${state.unreadMailCount}") } }) {
                                                Icon(dest.icon, contentDescription = dest.label)
                                            }
                                        } else {
                                            Icon(dest.icon, contentDescription = dest.label)
                                        }
                                    },
                                    label = { Text(dest.label, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = accent,
                                        selectedTextColor = accent,
                                        indicatorColor = accent.copy(alpha = 0.16f),
                                        unselectedIconColor = JapTextSecondary,
                                        unselectedTextColor = JapTextSecondary
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = JapSurface,
                            contentColor = JapTextPrimary
                        ) {
                            PRIMARY_DESTINATIONS.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    icon = { Icon(dest.icon, contentDescription = dest.label) },
                                    label = { Text(dest.label) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = accent,
                                        selectedTextColor = accent,
                                        indicatorColor = accent.copy(alpha = 0.16f),
                                        unselectedIconColor = JapTextSecondary,
                                        unselectedTextColor = JapTextSecondary
                                    ),
                                    modifier = Modifier.testTag(dest.testTag)
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                        val bannerMsg = state.errorBanner ?: state.statusBanner
                        val isError = state.errorBanner != null
                        AnimatedVisibility(visible = !bannerMsg.isNullOrBlank()) {
                            val col = if (isError) JapRed else JapEmerald
                            Surface(
                                color = col.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, col.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isError) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = col,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = bannerMsg.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JapTextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { viewModel.clearBanners() },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss message", tint = JapTextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = JapRoutes.OVERVIEW,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        ) {
                            composable(JapRoutes.OVERVIEW) {
                                OverviewScreen(
                                    state = state,
                                    onCreateWallet = { viewModel.createNewHdIdentity(12) },
                                    onNavigateToIdentity = { navigateTo(JapRoutes.IDENTITY) },
                                    onNavigateToDomains = { tab ->
                                        domainsInitialTab = if (tab == "renewals") 1 else 0
                                        navigateTo(JapRoutes.DOMAINS)
                                    },
                                    onSelectEcosystemSite = viewModel::selectEcosystemSite,
                                    onSimulateEcosystemSso = viewModel::simulateEcosystemPassSignIn,
                                    onSaveProfile = viewModel::saveAccountProfile,
                                    onRefreshPortfolio = { viewModel.refreshPolygonPortfolio() },
                                    onToggleMaskBalances = viewModel::toggleMaskUsdBalances,
                                    onSetActivityFilter = viewModel::setActivityFilter,
                                    onSetActivityWindowDays = viewModel::setActivityWindowDays,
                                    onBuildExportJson = viewModel::buildActivityExportJson
                                )
                            }

                            composable(JapRoutes.IDENTITY) {
                                IdentityScreen(
                                    state = state,
                                    onCreateHdIdentity = viewModel::createNewHdIdentity,
                                    onImportMnemonic = viewModel::importHdMnemonic,
                                    onImportWatchOnly = viewModel::importWatchOnlyAddress,
                                    onSignOwnershipProof = viewModel::generateAndSignOwnershipProof,
                                    onBindPreferredHandle = viewModel::setPreferredJapHandle,
                                    onSelectTheme = viewModel::setIdentityThemeSelection,
                                    onDismissNewMnemonic = viewModel::dismissNewMnemonicNotice,
                                    onConfirmSeedBackup = viewModel::markSeedBackupConfirmed,
                                    onImportVcPayload = viewModel::importCredentialFromQrOrJson
                                )
                            }

                            composable(JapRoutes.DOMAINS) {
                                DomainsScreen(
                                    state = state,
                                    initialTab = domainsInitialTab,
                                    onSearchQueryChange = viewModel::updateDomainSearchQuery,
                                    onClaimDomain = viewModel::claimJapDomain,
                                    onToggleAutoRenew = viewModel::toggleDomainAutoRenew,
                                    onRenewDomain = viewModel::renewDomainSubscription,
                                    onSetSubscriptionStatus = viewModel::setDomainSubscriptionStatus,
                                    onTransferDomain = viewModel::transferDomainOwnership,
                                    onEvaluateTransferPreflight = viewModel::evaluatePreflightTransfer,
                                    onSendCryptoTransfer = viewModel::sendSignedCryptoTransfer
                                )
                            }

                            composable(JapRoutes.MAIL) {
                                JapMailScreen(
                                    state = state,
                                    onGenerateMailKeypair = viewModel::generateAndRegisterMailKeypair,
                                    onSendMail = { recip, subj, body, replyTo, sig ->
                                        viewModel.sendEncryptedJapMail(recip, subj, body, replyTo, sig)
                                    },
                                    onMarkRead = viewModel::markMailRead,
                                    onSaveContact = viewModel::saveOrUpdateContact,
                                    onDeleteContact = viewModel::deleteContact,
                                    onSaveTemplate = viewModel::saveMailTemplate,
                                    onDeleteTemplate = viewModel::deleteMailTemplate,
                                    onSaveEmailSignature = viewModel::saveSignedEmailSignature,
                                    onExportRecoveryBundle = viewModel::exportMailRecoveryBundle,
                                    onRestoreRecoveryBundle = viewModel::restoreMailRecoveryBundle
                                )
                            }

                            composable(JapRoutes.SECURITY) {
                                SecurityCenterScreen(
                                    state = state,
                                    activity = activity,
                                    onEnrollPasscodeVault = viewModel::enrollPasscodeVault,
                                    onEnrollBiometricVault = viewModel::enrollBiometricVault,
                                    onDisableVault = viewModel::disableVaultEncryption,
                                    onLockNow = { viewModel.lockVaultNow() },
                                    onSetAutoLockMinutes = viewModel::setAutoLockMinutes,
                                    onRevealSeed = viewModel::requestRevealSeedPhrase,
                                    onHideSeed = viewModel::hideRevealedSeedPhrases,
                                    onRunTestRecovery = viewModel::runTestRecoveryDryRun,
                                    onAddMultisigOwner = viewModel::addMultisigOwner,
                                    onUpdateMultisigThreshold = viewModel::updateMultisigThreshold,
                                    onCreateMultisigProposal = viewModel::createMultisigProposal,
                                    onConfirmMultisigProposal = viewModel::confirmMultisigProposal,
                                    onExecuteOrRejectProposal = viewModel::executeOrRejectProposal,
                                    onUpdateAlertSettings = viewModel::updateAlertSettings,
                                    onAcknowledgeAlert = viewModel::acknowledgeSmartAlert,
                                    onRegisterDevice = viewModel::registerSecurityDevice,
                                    onRevokeDevice = viewModel::revokeSecurityDevice,
                                    onIssueBackupCodes = viewModel::issueSingleUseBackupCodes,
                                    onVerifyBackupCode = viewModel::verifyBackupCode,
                                    onAddGuardian = viewModel::addGuardian,
                                    onRemoveGuardian = viewModel::removeGuardian,
                                    onInitiateRecovery = { dev -> viewModel.initiateRecoveryJourney(dev) },
                                    onApproveRecovery = viewModel::addGuardianApproval,
                                    onCancelRecovery = viewModel::cancelActiveRecovery
                                )
                            }

                            composable(JapRoutes.CREDENTIALS) {
                                CredentialsScreen(
                                    state = state,
                                    onImportVcPayload = viewModel::importCredentialFromQrOrJson,
                                    onIssueLocalVc = viewModel::issueLocalAttestedCredential,
                                    onToggleRevokeVc = viewModel::toggleCredentialRevocation,
                                    onSimulateTamperVc = viewModel::simulateCredentialTamper,
                                    onDeleteVc = viewModel::removeCredential,
                                    onAddTrustedIssuer = viewModel::addTrustedIssuer,
                                    onToggleIssuerTrust = viewModel::toggleIssuerTrust
                                )
                            }

                            composable(JapRoutes.VERIFY) {
                                JapVerifyScreen(
                                    state = state,
                                    onCreatePresentation = viewModel::createSelectiveDisclosurePresentation,
                                    onSerializePresentation = viewModel::serializePresentationToJson
                                )
                            }

                            composable(JapRoutes.DEVELOPERS) {
                                DeveloperPortalScreen(
                                    state = state,
                                    onCreateApp = viewModel::createDeveloperApp,
                                    onRotateAppKey = viewModel::rotateDeveloperAppKey,
                                    onToggleRevokeApp = viewModel::toggleDeveloperAppRevoke,
                                    onDeleteCustomApp = viewModel::deleteCustomDeveloperApp,
                                    onRunHandshakeTest = viewModel::runDeveloperHandshakeTest
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
