package app.akaread.data.preference

/**
 * This class stores the keys for the preferences in the application.
 */
object PreferenceKeys {
    const val nightMode = "night_mode"
    const val lightTheme = "light_theme"
    const val darkTheme = "dark_theme"
    const val themeDarkAmoled = "pref_theme_dark_amoled_key"

    const val startingTab = "starting_tab"

    const val shownOnboardingFlow = "shown_onboarding_flow"

    const val backToStart = "back_to_start"

    const val deniedA11FilePermission = "denied_a11_file_permission"

    const val enableTransitions = "pref_enable_transitions_key"

    const val highQualityRenderer = "pref_high_quality_renderer"
    const val webgpuUpscaler = "pref_webgpu_upscaler"
    const val webgpuDownscaler = "pref_webgpu_downscaler"
    const val webgpuTransitionAnimation = "pref_webgpu_transition_animation"
    const val webgpuAnime4k = "pref_webgpu_anime4k"
    const val webgpuAutoLevels = "pref_webgpu_auto_levels"
    const val webgpuAutoLevelsWhiteThreshold = "pref_webgpu_auto_levels_white_threshold"
    const val webgpuAutoLevelsStrength = "pref_webgpu_auto_levels_strength"
    const val webgpuColorizationPreset = "pref_webgpu_colorization_preset"
    const val webgpuEinkPreset = "pref_webgpu_eink_preset"

    const val pagerCutoutBehavior = "pager_cutout_behavior"

    const val doubleTapAnimationSpeed = "pref_double_tap_anim_speed"

    const val showPageNumber = "pref_show_page_number_key"

    const val fullscreen = "fullscreen"

    const val keepScreenOn = "pref_keep_screen_on_key"

    const val flashOnPageChange = "pref_reader_flash"

    const val flashDurationMillis = "pref_reader_flash_duration"

    const val flashPageInterval = "pref_reader_flash_interval"

    const val flashColor = "pref_reader_flash_color"

    const val trueEinkMode = "pref_true_eink_mode"

    const val trueEinkBoldTypography = "pref_true_eink_bold_typography"

    const val paginatedLibraryMode = "pref_paginated_library_mode"

    const val epdWaveformControl = "pref_epd_waveform_control"

    const val epdPreferRegal = "pref_epd_prefer_regal"

    const val epdFullRefreshInterval = "pref_epd_full_refresh_interval"

    const val frontlightEdgeGestures = "pref_frontlight_edge_gestures"

    const val readerBackgroundMusicEnabled = "pref_reader_background_music_enabled"

    const val readerBackgroundMusicVolume = "pref_reader_background_music_volume"

    const val customBrightness = "pref_custom_brightness_key"

    const val customBrightnessValue = "custom_brightness_value"

    const val colorFilter = "pref_color_filter_key"

    const val colorFilterValue = "color_filter_value"

    const val colorFilterMode = "color_filter_mode"

    const val scheduledColorFilter = "pref_scheduled_color_filter"

    const val scheduledColorFilterStart = "pref_scheduled_color_filter_start"

    const val scheduledColorFilterEnd = "pref_scheduled_color_filter_end"

    const val defaultReadingMode = "pref_default_reading_mode_key"

    const val defaultOrientationType = "pref_default_orientation_type_key"

    const val imageScaleType = "pref_image_scale_type_key"

    const val zoomStart = "pref_zoom_start_key"

    const val readerTheme = "pref_reader_theme_key"

    const val ambientEdgeBackground = "pref_reader_ambient_edge_background"

    const val magnifyingLoupeEnabled = "pref_reader_magnifying_loupe"

    const val magnifyingLoupeZoom = "pref_reader_magnifying_loupe_zoom"

    const val bookFoldShadowEnabled = "pref_reader_book_fold_shadow"

    const val bookFoldShadowIntensity = "pref_reader_book_fold_shadow_intensity"

    const val doublePageSpreadGapDp = "pref_reader_double_page_spread_gap_dp"

    const val virtualBlankPageAtStart = "pref_reader_virtual_blank_page_at_start"

    const val readerMicroStatusBar = "pref_reader_micro_status_bar"

    const val readerMicroStatusBatteryThreshold = "pref_reader_micro_status_battery_threshold"

    const val readerFoldablePostures = "pref_reader_foldable_postures"

    const val readerKeymapJson = "pref_reader_keymap_json"

    const val autoDetectWebtoonMode = "pref_auto_detect_webtoon_mode"

    const val autoWebtoonAspectThreshold = "pref_auto_webtoon_aspect_threshold"

    const val autoWebtoonOverrideSourceHint = "pref_auto_webtoon_override_source_hint"

    const val cropBorders = "crop_borders"

    const val cropBordersWebtoon = "crop_borders_webtoon"

    const val readWithLongTap = "reader_long_tap"

    const val readerShowFullMenuOnTap = "reader_show_full_menu_on_tap"

    const val autoScrollSpeed = "pref_reader_auto_scroll_speed"

    const val autoScrollControls = "pref_reader_auto_scroll_controls"

    const val readWithVolumeKeys = "reader_volume_keys"

    const val readWithVolumeKeysInverted = "reader_volume_keys_inverted"

    const val navigationModePager = "reader_navigation_mode_pager"

    const val navigationModeWebtoon = "reader_navigation_mode_webtoon"

    const val pagerNavInverted = "reader_tapping_inverted"

    const val webtoonNavInverted = "reader_tapping_inverted_webtoon"

    const val pageLayout = "page_layout"

    const val automaticSplitsPage = "automatic_splits_page"

    const val invertDoublePages = "invert_double_pages"

    const val dualPageRotateToFit = "pref_dual_page_rotate"

    const val dualPageRotateToFitInvert = "pref_dual_page_rotate_invert"

    const val webtoonPageLayout = "webtoon_page_layout"

    const val webtoonInvertDoublePages = "webtoon_invert_double_pages"

    const val dualPageRotateToFitWebtoon = "pref_dual_page_rotate_webtoon"

    const val dualPageRotateToFitInvertWebtoon = "pref_dual_page_rotate_invert_webtoon"

    const val readerBottomButtons = "reader_bottom_buttons"

    const val showNavigationOverlayNewUser = "reader_navigation_overlay_new_user"
    const val showNavigationOverlayNewUserWebtoon = "reader_navigation_overlay_new_user_webtoon"
    const val showNavigationOverlayOnStart = "reader_navigation_overlay_on_start"
    const val showReadingMode = "pref_show_reading_mode"

    const val preloadSize = "preload_size"

    const val loadAheadOnlyOverWifi = "pref_load_ahead_only_over_wifi"

    const val webtoonSidePadding = "webtoon_side_padding"

    const val webtoonDoubleTapZoomEnabled = "pref_enable_double_tap_zoom_webtoon"

    const val webtoonEnableZoomOut = "webtoon_enable_zoom_out"

    const val autoUpdateTrack = "pref_auto_update_manga_sync_key"

    const val trackMarkedAsRead = "track_marked_as_read"

    const val autoUpdateTrackOnMarkRead = "pref_auto_update_manga_on_mark_read"

    const val twowaySyncTracking = "two_way_sync_tracking"

    const val autoBindTrackers = "auto_bind_trackers"

    const val trackingsToAddOnline = "pref_tracking_for_online"

    const val lastUsedCatalogueSource = "last_catalogue_source"

    const val lastUsedCategory = "last_used_category"

    const val lastUsedCategoryAtTop = "last_used_category_at_top"

    const val catalogueAsList = "pref_display_catalogue_as_list"

    const val enabledLanguages = "source_languages"

    const val sourcesSort = "sources_sort"

    const val backupDirectory = "backup_directory"

    const val downloadsDirectory = "download_directory"

    const val baseStorageDirectory = "pref_storage_location"

    const val disallowNonAsciiFilenames = "disallow_non_ascii_filenames"

    const val enableChapterNameHash = "pref_enable_chapter_name_hash"

    const val autoClearChapterCache = "auto_clear_chapter_cache"

    const val downloadOnlyOverWifi = "pref_download_only_over_wifi_key"

    const val showLibrarySearchSuggestions = "show_library_search_suggestions"

    const val librarySearchSuggestion = "library_search_suggestion"

    const val numberOfBackups = "backup_slots"

    const val backupInterval = "backup_interval"

    const val lastAutoBackupTimestamp = "last_auto_backup_timestamp"

    const val lastSeenUpdatesTimestamp = "last_seen_updates_timestamp"

    const val unseenUpdatesCount = "unseen_updates_count"

    const val removeAfterReadSlots = "remove_after_read_slots"

    const val deleteRemovedChapters = "delete_removed_chapters"

    const val removeAfterMarkedAsRead = "pref_remove_after_marked_as_read_key"

    const val libraryUpdateInterval = "pref_library_update_interval_key"

    const val filterDownloaded = "pref_filter_downloaded_key"

    const val filterUnread = "pref_filter_unread_key"

    const val filterCompleted = "pref_filter_completed_key"

    const val filterTracked = "pref_filter_tracked_key"

    const val filterMangaType = "pref_filter_manga_type_key"

    const val randomSortSeed = "library_random_sort_seed"

    const val showEmptyCategoriesFiltering = "show_empty_categories_filtering"

    const val automaticExtUpdates = "automatic_ext_updates"

    const val installedExtensionsOrder = "installed_extensions_order"

    const val autoHideHopper = "autohide_hopper"

    const val hopperLongPress = "hopper_long_press"

    const val onlySearchPinned = "only_search_pinned"

    const val expandSourceMangaDescription = "expand_source_manga_description"

    const val fetchMangaChapters = "fetch_manga_chapters"

    const val onlySearchWithResults = "only_search_with_results"

    const val showBrowseSearchHistory = "show_browse_search_history"

    const val browseSearchHistory = "browse_search_history"

    const val savedSearches = "saved_searches"

    const val downloadNew = "download_new"

    const val downloadNewUnreadChaptersOnly = "download_new_unread_chapters_only"

    const val libraryLayout = "pref_display_library_layout"

    const val libraryCategoryTabs = "pref_library_category_tabs"

    const val gridSize = "grid_size_float"

    const val portraitColumns = "pref_library_columns_portrait"

    const val landscapeColumns = "pref_library_columns_landscape"

    const val uniformGrid = "uniform_grid"

    const val outlineOnCovers = "outline_on_covers"

    const val dateFormat = "app_date_format"

    const val timeFormat = "app_time_format"

    const val relativeTime = "relative_time"

    const val defaultCategory = "default_category"

    const val skipRead = "skip_read"

    const val skipFiltered = "skip_filtered"

    const val downloadBadge = "display_download_badge"

    const val localBadge = "pref_local_badge_key"

    const val languageBadge = "display_language_badge"

    const val sourceBadge = "display_source_badge"

    const val useBiometrics = "use_biometrics"

    const val lockAfter = "lock_after"

    const val lastUnlock = "last_unlock"

    const val hideNotificationContent = "hide_notification_content"

    const val removeArticles = "remove_articles"

    const val skipPreMigration = "skip_pre_migration"

    const val refreshCoversToo = "refresh_covers_too"

    const val autoUpdateMetadata = "auto_update_metadata"

    const val autoUpdateMangaTitles = "pref_update_library_manga_titles"

    const val notifyHiatusReturnAndFinale = "notify_hiatus_return_and_finale"

    const val showDLsInRecents = "show_dls_in_recents"
    const val showRemHistoryInRecents = "show_rem_history_in_recents"
    const val showReadInAllRecents = "show_read_in_all_recents"
    const val showTitleFirstInRecents = "show_title_first_in_recents"
    const val showChapterThumbnailsInRecents = "show_chapter_thumbnails_in_recents"

    const val filterUpdatesDownloaded = "pref_filter_updates_downloaded"
    const val filterUpdatesUnread = "pref_filter_updates_unread"
    const val filterUpdatesStarted = "pref_filter_updates_started"
    const val filterUpdatesBookmarked = "pref_filter_updates_bookmarked"

    const val swipeChapterToEndAction = "pref_chapter_swipe_start_action"
    const val swipeChapterToStartAction = "pref_chapter_swipe_end_action"

    const val showUpdatedTime = "show_updated_time"

    const val categoryNumberOfItems = "display_number_of_items"

    const val alwaysShowChapterTransition = "always_show_chapter_transition"

    const val showChapterDiscussions = "show_chapter_discussions"

    const val inMemoryCbzPacking = "in_memory_cbz_packing"

    const val migrateDownloadsInPlace = "migrate_downloads_in_place"

    const val hideBottomNavOnScroll = "hide_bottom_nav_on_scroll"

    const val sideNavIconAlignment = "pref_side_nav_icon_alignment"

    const val sideNavExpanded = "side_nav_expanded"

    const val showSeriesInShortcuts = "show_series_shortcuts"
    const val showSourcesInShortcuts = "show_sources_shortcuts"
    const val openChapterInShortcuts = "open_chapter_shortcuts"

    const val dohProvider = "doh_provider"

    const val verboseLogging = "verbose_logging"

    const val redactSensitiveHeaders = "redact_sensitive_headers"

    const val useShizuku = "use_shizuku"

    const val forceBypassCloudflare = "pref_force_bypass_cloudflare"

    val flareSolverrUrl = Preference.privateKey("flaresolverr_url")
    val useFlareSolverr = Preference.privateKey("use_flaresolverr")

    const val showNsfwSource = "show_nsfw_source"

    const val maxContentRating = "max_content_rating"

    const val enabledContentWarnings = "enabled_content_warnings"

    const val applyContentWarningsToInstalled = "apply_content_warnings_to_installed"

    const val themeMangaDetails = "theme_manga_details"

    const val renderDescriptionImages = "render_description_images"

    const val showChapterMissingWarnings = "show_chapter_missing_warnings"

    const val incognitoMode = "incognito_mode"

    const val incognitoExtensions = "incognito_extensions"

    const val sideNavMode = "side_nav_mode"

    const val shouldAutoUpdate = "should_auto_update"

    const val autoUpdateExtensions = "auto_update_extensions"

    const val skipUpdateVersion = "pref_skip_update_version"

    const val confirmMassDownload = "pref_confirm_mass_download"

    const val defaultChapterFilterByRead = "default_chapter_filter_by_read"

    const val defaultChapterFilterByDownloaded = "default_chapter_filter_by_downloaded"

    const val defaultChapterFilterByBookmarked = "default_chapter_filter_by_bookmarked"

    const val defaultChapterFilterByAccess = "default_chapter_filter_by_access"

    const val defaultChapterSortBySourceOrNumber = "default_chapter_sort_by_source_or_number" // and upload date

    const val defaultChapterSortByAscendingOrDescending = "default_chapter_sort_by_ascending_or_descending"

    const val coverRatios = "cover_ratio"

    const val coverColors = "cover_colors"

    const val hideChapterTitles = "hide_chapter_titles"

    const val showChapterThumbnailsByDefault = "show_chapter_thumbnails_by_default"

    const val chaptersDescAsDefault = "chapters_desc_as_default"

    const val readerVerticalSeekbarModes = "reader_vertical_seekbar_modes"

    const val readerVerticalSeekbarDockLeft = "reader_vertical_seekbar_dock_left"

    const val readerVerticalSeekbarHeightPercent = "reader_vertical_seekbar_height_percent"

    const val readerBackToPreviousPage = "reader_back_to_previous_page"

    const val separateBackupsDirectory = "pref_backups_location"

    const val backupEncryptionEnabled = "pref_backup_encryption_enabled"
    val backupEncryptionPassphrase = Preference.privateKey("backup_encryption_passphrase")

    const val syncExcludeDevicePreferences = "pref_sync_exclude_device_preferences"
    const val syncDeviceSkipKeys = "pref_sync_device_skip_keys"

    const val syncYomiHost = "pref_syncyomi_host"
    val syncYomiApiKey = Preference.privateKey("syncyomi_api_key")
    const val syncYomiCursor = "pref_syncyomi_cursor"
    const val syncDeviceId = "pref_sync_device_id"

    const val webDavUrl = "pref_webdav_url"
    val webDavUsername = Preference.privateKey("webdav_username")
    val webDavPassword = Preference.privateKey("webdav_password")
    const val webDavRemotePath = "pref_webdav_remote_path"
    const val webDavLastEtag = "pref_webdav_last_etag"

    const val googleDriveClientId = "pref_gdrive_client_id"
    val googleDriveAccessToken = Preference.privateKey("gdrive_access_token")
    val googleDriveRefreshToken = Preference.privateKey("gdrive_refresh_token")

    const val koSyncServerUrl = "pref_kosync_server_url"
    val koSyncUsername = Preference.privateKey("kosync_username")
    val koSyncPasswordHash = Preference.privateKey("kosync_password_hash")
    const val koSyncDeviceName = "pref_kosync_device_name"

    const val mergedSeriesConfigs = "merged_series_configs"

    const val scanlatorPriorityConfigs = "scanlator_priority_configs"

    const val excludeBlankScanlators = "exclude_blank_scanlators"

    const val syncReadAcrossDuplicateChapters = "sync_read_across_duplicate_chapters"

    const val enableDownloadFallback = "enable_download_fallback"

    const val freezeFinishedSeriesStats = "freeze_finished_series_stats"

    const val dailyReadingGoalMinutes = "daily_reading_goal_minutes"

    const val readerShowPageDogEar = "reader_show_page_dog_ear"

    const val readerDefaultBookmarkTag = "reader_default_bookmark_tag"

    const val readerThumbnailGridColumns = "reader_thumbnail_grid_columns"

    const val groupChaptersByVolume = "group_chapters_by_volume"

    const val guidedViewEnabled = "guided_view_enabled"

    const val smartWebtoonGutterSplit = "smart_webtoon_gutter_split"

    val owOcrEndpointUrl = Preference.privateKey("owocr_endpoint_url")

    const val pdfRenderScale = "pdf_render_scale"

    const val offlineMode = "offline_mode"

    const val liveUpdateNotifications = "pref_live_update_notifications"

    const val themeColoredAmoled = "pref_theme_colored_amoled"

    const val customThemesJson = "pref_custom_themes_json"

    const val activeLightCustomThemeId = "pref_active_light_custom_theme_id"

    const val activeDarkCustomThemeId = "pref_active_dark_custom_theme_id"

    const val downloadScheduleEnabled = "pref_download_schedule_enabled"
    const val downloadScheduleStartMinutes = "pref_download_schedule_start_minutes"
    const val downloadScheduleEndMinutes = "pref_download_schedule_end_minutes"
    const val downloadScheduleRequireCharging = "pref_download_schedule_require_charging"
    const val downloadScheduleRequireBatteryNotLow = "pref_download_schedule_require_battery_not_low"
    const val downloadScheduleRequireUnmetered = "pref_download_schedule_require_unmetered"

    const val splitLocalTankobonArchives = "pref_split_local_tankobon_archives"

    const val ereaderExportPreset = "pref_ereader_export_preset"

    const val downloadIndexMigrated = "__APP_STATE_download_index_migrated_v1"

    const val calibreLastHost = "calibre_last_host"

    const val calibreLastPort = "calibre_last_port"

    val calibreWirelessPassword = Preference.privateKey("calibre_wireless_password")

    const val calibreAllowRemoteDelete = "calibre_allow_remote_delete"

    const val castReceiverPort = "cast_receiver_port"

    const val castFitMode = "cast_fit_mode"

    const val castOrientation = "cast_orientation"
}
