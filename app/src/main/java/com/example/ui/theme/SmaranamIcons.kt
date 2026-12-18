package com.example.ui.theme

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Compact set of the ~20 non-core Material icons used in Smaranam.
 * Keeping these inline lets us omit `material-icons-extended` (~25+ MB of unused icon classes).
 */
object SmaranamIcons {

    val Flag: ImageVector by lazy {
        materialIcon(name = "Rounded.Flag") {
            materialPath {
                moveTo(14.4f, 6.0f)
                lineTo(14.0f, 4.0f)
                horizontalLineTo(5.0f)
                verticalLineTo(21.0f)
                horizontalLineTo(7.0f)
                verticalLineTo(14.0f)
                horizontalLineTo(12.6f)
                lineTo(13.0f, 16.0f)
                horizontalLineTo(20.0f)
                verticalLineTo(6.0f)
                horizontalLineTo(14.4f)
                close()
            }
        }
    }

    val FlagOutlined: ImageVector by lazy {
        materialIcon(name = "Outlined.Flag") {
            materialPath {
                moveTo(12.36f, 6.0f)
                lineTo(12.76f, 8.0f)
                horizontalLineTo(18.0f)
                verticalLineTo(14.0f)
                horizontalLineTo(14.64f)
                lineTo(14.24f, 12.0f)
                horizontalLineTo(7.0f)
                verticalLineTo(6.0f)
                horizontalLineTo(12.36f)
                moveTo(14.0f, 4.0f)
                horizontalLineTo(5.0f)
                verticalLineTo(21.0f)
                horizontalLineTo(7.0f)
                verticalLineTo(14.0f)
                horizontalLineTo(12.6f)
                lineTo(13.0f, 16.0f)
                horizontalLineTo(20.0f)
                verticalLineTo(6.0f)
                horizontalLineTo(14.4f)
                lineTo(14.0f, 4.0f)
                close()
            }
        }
    }

    val Shield: ImageVector by lazy {
        materialIcon(name = "Rounded.Shield") {
            materialPath {
                moveTo(12.0f, 2.0f)
                lineTo(4.0f, 5.0f)
                verticalLineTo(11.09f)
                curveTo(4.0f, 16.14f, 7.41f, 20.85f, 12.0f, 22.0f)
                curveTo(16.59f, 20.85f, 20.0f, 16.14f, 20.0f, 11.09f)
                verticalLineTo(5.0f)
                lineTo(12.0f, 2.0f)
                close()
            }
        }
    }

    val ShieldOutlined: ImageVector by lazy {
        materialIcon(name = "Outlined.Shield") {
            materialPath {
                moveTo(12.0f, 2.0f)
                lineTo(4.0f, 5.0f)
                verticalLineTo(11.09f)
                curveTo(4.0f, 16.14f, 7.41f, 20.85f, 12.0f, 22.0f)
                curveTo(16.59f, 20.85f, 20.0f, 16.14f, 20.0f, 11.09f)
                verticalLineTo(5.0f)
                lineTo(12.0f, 2.0f)
                close()
                moveTo(18.0f, 11.09f)
                curveTo(18.0f, 15.09f, 15.45f, 18.79f, 12.0f, 19.92f)
                curveTo(8.55f, 18.79f, 6.0f, 15.10f, 6.0f, 11.09f)
                verticalLineTo(6.39f)
                lineTo(12.0f, 4.14f)
                lineTo(18.0f, 6.39f)
                verticalLineTo(11.09f)
                close()
            }
        }
    }

    val Security: ImageVector by lazy {
        materialIcon(name = "Rounded.Security") {
            materialPath {
                moveTo(12.0f, 1.0f)
                lineTo(3.0f, 5.0f)
                verticalLineTo(11.0f)
                curveTo(3.0f, 16.55f, 6.84f, 21.74f, 12.0f, 23.0f)
                curveTo(17.16f, 21.74f, 21.0f, 16.55f, 21.0f, 11.0f)
                verticalLineTo(5.0f)
                lineTo(12.0f, 1.0f)
                close()
                moveTo(12.0f, 11.99f)
                horizontalLineTo(19.0f)
                curveTo(18.47f, 16.11f, 15.72f, 19.78f, 12.0f, 20.93f)
                verticalLineTo(12.0f)
                horizontalLineTo(5.0f)
                verticalLineTo(6.3f)
                lineTo(12.0f, 3.19f)
                verticalLineTo(11.99f)
                close()
            }
        }
    }

    val AdminPanelSettings: ImageVector by lazy {
        materialIcon(name = "Rounded.AdminPanelSettings") {
            materialPath {
                moveTo(17.0f, 11.0f)
                curveTo(14.24f, 11.0f, 12.0f, 13.24f, 12.0f, 16.0f)
                curveTo(12.0f, 18.76f, 14.24f, 21.0f, 17.0f, 21.0f)
                curveTo(19.76f, 21.0f, 22.0f, 18.76f, 22.0f, 16.0f)
                curveTo(22.0f, 13.24f, 19.76f, 11.0f, 17.0f, 11.0f)
                close()
                moveTo(17.0f, 13.0f)
                curveTo(17.83f, 13.0f, 18.5f, 13.67f, 18.5f, 14.5f)
                curveTo(18.5f, 15.33f, 17.83f, 16.0f, 17.0f, 16.0f)
                curveTo(16.17f, 16.0f, 15.5f, 15.33f, 15.5f, 14.5f)
                curveTo(15.5f, 13.67f, 16.17f, 13.0f, 17.0f, 13.0f)
                close()
                moveTo(17.0f, 19.3f)
                curveTo(15.75f, 19.3f, 14.65f, 18.66f, 14.0f, 17.68f)
                curveTo(14.03f, 16.69f, 16.0f, 16.15f, 17.0f, 16.15f)
                curveTo(18.0f, 16.15f, 19.97f, 16.69f, 20.0f, 17.68f)
                curveTo(19.35f, 18.66f, 18.25f, 19.3f, 17.0f, 19.3f)
                close()
                moveTo(12.0f, 1.0f)
                lineTo(3.0f, 5.0f)
                verticalLineTo(11.09f)
                curveTo(3.0f, 16.14f, 6.41f, 20.85f, 11.0f, 22.0f)
                curveTo(10.35f, 20.5f, 10.0f, 18.8f, 10.0f, 17.0f)
                curveTo(10.0f, 12.03f, 14.03f, 8.0f, 19.0f, 8.0f)
                curveTo(19.7f, 8.0f, 20.38f, 8.08f, 21.0f, 8.24f)
                verticalLineTo(5.0f)
                lineTo(12.0f, 1.0f)
                close()
            }
        }
    }

    val NotificationsActive: ImageVector by lazy {
        materialIcon(name = "Rounded.NotificationsActive") {
            materialPath {
                moveTo(12.0f, 22.0f)
                curveTo(13.1f, 22.0f, 14.0f, 21.1f, 14.0f, 20.0f)
                horizontalLineTo(10.0f)
                curveTo(10.0f, 21.1f, 10.9f, 22.0f, 12.0f, 22.0f)
                close()
                moveTo(18.0f, 16.0f)
                verticalLineTo(11.0f)
                curveTo(18.0f, 7.93f, 16.37f, 5.36f, 13.5f, 4.68f)
                verticalLineTo(4.0f)
                curveTo(13.5f, 3.17f, 12.83f, 2.5f, 12.0f, 2.5f)
                curveTo(11.17f, 2.5f, 10.5f, 3.17f, 10.5f, 4.0f)
                verticalLineTo(4.68f)
                curveTo(7.64f, 5.36f, 6.0f, 7.92f, 6.0f, 11.0f)
                verticalLineTo(16.0f)
                lineTo(4.0f, 18.0f)
                verticalLineTo(19.0f)
                horizontalLineTo(20.0f)
                verticalLineTo(18.0f)
                lineTo(18.0f, 16.0f)
                close()
            }
        }
    }

    val Palette: ImageVector by lazy {
        materialIcon(name = "Rounded.Palette") {
            materialPath {
                moveTo(12.0f, 3.0f)
                curveTo(7.03f, 3.0f, 3.0f, 7.03f, 3.0f, 12.0f)
                curveTo(3.0f, 16.97f, 7.03f, 21.0f, 12.0f, 21.0f)
                curveTo(12.83f, 21.0f, 13.5f, 20.33f, 13.5f, 19.5f)
                curveTo(13.5f, 19.11f, 13.35f, 18.76f, 13.11f, 18.49f)
                curveTo(12.88f, 18.23f, 12.73f, 17.88f, 12.73f, 17.5f)
                curveTo(12.73f, 16.67f, 13.4f, 16.0f, 14.23f, 16.0f)
                horizontalLineTo(16.0f)
                curveTo(18.76f, 16.0f, 21.0f, 13.76f, 21.0f, 11.0f)
                curveTo(21.0f, 6.58f, 16.97f, 3.0f, 12.0f, 3.0f)
                close()
                moveTo(6.5f, 12.0f)
                curveTo(5.67f, 12.0f, 5.0f, 11.33f, 5.0f, 10.5f)
                curveTo(5.0f, 9.67f, 5.67f, 9.0f, 6.5f, 9.0f)
                curveTo(7.33f, 9.0f, 8.0f, 9.67f, 8.0f, 10.5f)
                curveTo(8.0f, 11.33f, 7.33f, 12.0f, 6.5f, 12.0f)
                close()
                moveTo(9.5f, 8.0f)
                curveTo(8.67f, 8.0f, 8.0f, 7.33f, 8.0f, 6.5f)
                curveTo(8.0f, 5.67f, 8.67f, 5.0f, 9.5f, 5.0f)
                curveTo(10.33f, 5.0f, 11.0f, 5.67f, 11.0f, 6.5f)
                curveTo(11.0f, 7.33f, 10.33f, 8.0f, 9.5f, 8.0f)
                close()
                moveTo(14.5f, 8.0f)
                curveTo(13.67f, 8.0f, 13.0f, 7.33f, 13.0f, 6.5f)
                curveTo(13.0f, 5.67f, 13.67f, 5.0f, 14.5f, 5.0f)
                curveTo(15.33f, 5.0f, 16.0f, 5.67f, 16.0f, 6.5f)
                curveTo(16.0f, 7.33f, 15.33f, 8.0f, 14.5f, 8.0f)
                close()
                moveTo(17.5f, 12.0f)
                curveTo(16.67f, 12.0f, 16.0f, 11.33f, 16.0f, 10.5f)
                curveTo(16.0f, 9.67f, 16.67f, 9.0f, 17.5f, 9.0f)
                curveTo(18.33f, 9.0f, 19.0f, 9.67f, 19.0f, 10.5f)
                curveTo(19.0f, 11.33f, 18.33f, 12.0f, 17.5f, 12.0f)
                close()
            }
        }
    }

    val Schedule: ImageVector by lazy {
        materialIcon(name = "Rounded.Schedule") {
            materialPath {
                moveTo(11.99f, 2.0f)
                curveTo(6.47f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
                curveTo(2.0f, 17.52f, 6.47f, 22.0f, 11.99f, 22.0f)
                curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
                curveTo(22.0f, 6.48f, 17.52f, 2.0f, 11.99f, 2.0f)
                close()
                moveTo(12.0f, 20.0f)
                curveTo(7.58f, 20.0f, 4.0f, 16.42f, 4.0f, 12.0f)
                curveTo(4.0f, 7.58f, 7.58f, 4.0f, 12.0f, 4.0f)
                curveTo(16.42f, 4.0f, 20.0f, 7.58f, 20.0f, 12.0f)
                curveTo(20.0f, 16.42f, 16.42f, 20.0f, 12.0f, 20.0f)
                close()
                moveTo(12.5f, 7.0f)
                horizontalLineTo(11.0f)
                verticalLineTo(13.0f)
                lineTo(16.25f, 16.15f)
                lineTo(17.0f, 14.92f)
                lineTo(12.5f, 12.25f)
                verticalLineTo(7.0f)
                close()
            }
        }
    }

    val Stop: ImageVector by lazy {
        materialIcon(name = "Rounded.Stop") {
            materialPath {
                moveTo(8.0f, 6.0f)
                horizontalLineTo(16.0f)
                curveTo(17.1f, 6.0f, 18.0f, 6.9f, 18.0f, 8.0f)
                verticalLineTo(16.0f)
                curveTo(18.0f, 17.1f, 17.1f, 18.0f, 16.0f, 18.0f)
                horizontalLineTo(8.0f)
                curveTo(6.9f, 18.0f, 6.0f, 17.1f, 6.0f, 16.0f)
                verticalLineTo(8.0f)
                curveTo(6.0f, 6.9f, 6.9f, 6.0f, 8.0f, 6.0f)
                close()
            }
        }
    }

    val DeleteOutline: ImageVector by lazy {
        materialIcon(name = "Rounded.DeleteOutline") {
            materialPath {
                moveTo(6.0f, 19.0f)
                curveTo(6.0f, 20.1f, 6.9f, 21.0f, 8.0f, 21.0f)
                horizontalLineTo(16.0f)
                curveTo(17.1f, 21.0f, 18.0f, 20.1f, 18.0f, 19.0f)
                verticalLineTo(7.0f)
                horizontalLineTo(6.0f)
                verticalLineTo(19.0f)
                close()
                moveTo(8.0f, 9.0f)
                horizontalLineTo(16.0f)
                verticalLineTo(19.0f)
                horizontalLineTo(8.0f)
                verticalLineTo(9.0f)
                close()
                moveTo(15.5f, 4.0f)
                lineTo(14.5f, 3.0f)
                horizontalLineTo(9.5f)
                lineTo(8.5f, 4.0f)
                horizontalLineTo(5.0f)
                verticalLineTo(6.0f)
                horizontalLineTo(19.0f)
                verticalLineTo(4.0f)
                horizontalLineTo(15.5f)
                close()
            }
        }
    }

    val AddCircleOutline: ImageVector by lazy {
        materialIcon(name = "Rounded.AddCircleOutline") {
            materialPath {
                moveTo(13.0f, 7.0f)
                horizontalLineTo(11.0f)
                verticalLineTo(11.0f)
                horizontalLineTo(7.0f)
                verticalLineTo(13.0f)
                horizontalLineTo(11.0f)
                verticalLineTo(17.0f)
                horizontalLineTo(13.0f)
                verticalLineTo(13.0f)
                horizontalLineTo(17.0f)
                verticalLineTo(11.0f)
                horizontalLineTo(13.0f)
                verticalLineTo(7.0f)
                close()
                moveTo(12.0f, 2.0f)
                curveTo(6.48f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
                curveTo(2.0f, 17.52f, 6.48f, 22.0f, 12.0f, 22.0f)
                curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
                curveTo(22.0f, 6.48f, 17.52f, 2.0f, 12.0f, 2.0f)
                close()
                moveTo(12.0f, 20.0f)
                curveTo(7.59f, 20.0f, 4.0f, 16.41f, 4.0f, 12.0f)
                curveTo(4.0f, 7.59f, 7.59f, 4.0f, 12.0f, 4.0f)
                curveTo(16.41f, 4.0f, 20.0f, 7.59f, 20.0f, 12.0f)
                curveTo(20.0f, 16.41f, 16.41f, 20.0f, 12.0f, 20.0f)
                close()
            }
        }
    }

    val MoreHoriz: ImageVector by lazy {
        materialIcon(name = "Rounded.MoreHoriz") {
            materialPath {
                moveTo(6.0f, 10.0f)
                curveTo(4.9f, 10.0f, 4.0f, 10.9f, 4.0f, 12.0f)
                curveTo(4.0f, 13.1f, 4.9f, 14.0f, 6.0f, 14.0f)
                curveTo(7.1f, 14.0f, 8.0f, 13.1f, 8.0f, 12.0f)
                curveTo(8.0f, 10.9f, 7.1f, 10.0f, 6.0f, 10.0f)
                close()
                moveTo(18.0f, 10.0f)
                curveTo(16.9f, 10.0f, 16.0f, 10.9f, 16.0f, 12.0f)
                curveTo(16.0f, 13.1f, 16.9f, 14.0f, 18.0f, 14.0f)
                curveTo(19.1f, 14.0f, 20.0f, 13.1f, 20.0f, 12.0f)
                curveTo(20.0f, 10.9f, 19.1f, 10.0f, 18.0f, 10.0f)
                close()
                moveTo(12.0f, 10.0f)
                curveTo(10.9f, 10.0f, 10.0f, 10.9f, 10.0f, 12.0f)
                curveTo(10.0f, 13.1f, 10.9f, 14.0f, 12.0f, 14.0f)
                curveTo(13.1f, 14.0f, 14.0f, 13.1f, 14.0f, 12.0f)
                curveTo(14.0f, 10.9f, 13.1f, 10.0f, 12.0f, 10.0f)
                close()
            }
        }
    }

    val Public: ImageVector by lazy {
        materialIcon(name = "Rounded.Public") {
            materialPath {
                moveTo(12.0f, 2.0f)
                curveTo(6.48f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
                curveTo(2.0f, 17.52f, 6.48f, 22.0f, 12.0f, 22.0f)
                curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
                curveTo(22.0f, 6.48f, 17.52f, 2.0f, 12.0f, 2.0f)
                close()
                moveTo(11.0f, 19.93f)
                curveTo(7.05f, 19.44f, 4.0f, 16.08f, 4.0f, 12.0f)
                curveTo(4.0f, 11.38f, 4.08f, 10.79f, 4.21f, 10.21f)
                lineTo(9.0f, 15.0f)
                verticalLineTo(16.0f)
                curveTo(9.0f, 17.1f, 9.9f, 18.0f, 11.0f, 18.0f)
                verticalLineTo(19.93f)
                close()
                moveTo(17.9f, 17.39f)
                curveTo(17.64f, 16.58f, 16.9f, 16.0f, 16.0f, 16.0f)
                horizontalLineTo(15.0f)
                verticalLineTo(13.0f)
                curveTo(15.0f, 12.45f, 14.55f, 12.0f, 14.0f, 12.0f)
                horizontalLineTo(8.0f)
                verticalLineTo(10.0f)
                horizontalLineTo(10.0f)
                curveTo(10.55f, 10.0f, 11.0f, 9.55f, 11.0f, 9.0f)
                verticalLineTo(7.0f)
                horizontalLineTo(13.0f)
                curveTo(14.1f, 7.0f, 15.0f, 6.1f, 15.0f, 5.0f)
                verticalLineTo(4.59f)
                curveTo(17.93f, 5.78f, 20.0f, 8.65f, 20.0f, 12.0f)
                curveTo(20.0f, 14.08f, 19.2f, 15.97f, 17.9f, 17.39f)
                close()
            }
        }
    }

    val HourglassTop: ImageVector by lazy {
        materialIcon(name = "Rounded.HourglassTop") {
            materialPath {
                moveTo(6.0f, 2.0f)
                lineTo(6.01f, 8.0f)
                lineTo(10.0f, 12.0f)
                lineTo(6.01f, 16.01f)
                lineTo(6.0f, 22.0f)
                horizontalLineTo(18.0f)
                verticalLineTo(16.0f)
                lineTo(14.0f, 12.0f)
                lineTo(18.0f, 8.01f)
                verticalLineTo(2.0f)
                horizontalLineTo(6.0f)
                close()
                moveTo(16.0f, 16.5f)
                verticalLineTo(20.0f)
                horizontalLineTo(8.0f)
                verticalLineTo(16.5f)
                lineTo(12.0f, 12.5f)
                lineTo(16.0f, 16.5f)
                close()
            }
        }
    }

    val LockOpen: ImageVector by lazy {
        materialIcon(name = "Rounded.LockOpen") {
            materialPath {
                moveTo(12.0f, 17.0f)
                curveTo(13.1f, 17.0f, 14.0f, 16.1f, 14.0f, 15.0f)
                curveTo(14.0f, 13.9f, 13.1f, 13.0f, 12.0f, 13.0f)
                curveTo(10.9f, 13.0f, 10.0f, 13.9f, 10.0f, 15.0f)
                curveTo(10.0f, 16.1f, 10.9f, 17.0f, 12.0f, 17.0f)
                close()
                moveTo(18.0f, 8.0f)
                horizontalLineTo(17.0f)
                verticalLineTo(6.0f)
                curveTo(17.0f, 3.24f, 14.76f, 1.0f, 12.0f, 1.0f)
                curveTo(9.72f, 1.0f, 7.8f, 2.52f, 7.19f, 4.6f)
                lineTo(9.1f, 5.18f)
                curveTo(9.46f, 3.92f, 10.63f, 3.0f, 12.0f, 3.0f)
                curveTo(13.66f, 3.0f, 15.0f, 4.34f, 15.0f, 6.0f)
                verticalLineTo(8.0f)
                horizontalLineTo(6.0f)
                curveTo(4.9f, 8.0f, 4.0f, 8.9f, 4.0f, 10.0f)
                verticalLineTo(20.0f)
                curveTo(4.0f, 21.1f, 4.9f, 22.0f, 6.0f, 22.0f)
                horizontalLineTo(18.0f)
                curveTo(19.1f, 22.0f, 20.0f, 21.1f, 20.0f, 20.0f)
                verticalLineTo(10.0f)
                curveTo(20.0f, 8.9f, 19.1f, 8.0f, 18.0f, 8.0f)
                close()
                moveTo(18.0f, 20.0f)
                horizontalLineTo(6.0f)
                verticalLineTo(10.0f)
                horizontalLineTo(18.0f)
                verticalLineTo(20.0f)
                close()
            }
        }
    }

    val ErrorOutline: ImageVector by lazy {
        materialIcon(name = "Rounded.ErrorOutline") {
            materialPath {
                moveTo(11.0f, 15.0f)
                horizontalLineTo(13.0f)
                verticalLineTo(17.0f)
                horizontalLineTo(11.0f)
                verticalLineTo(15.0f)
                close()
                moveTo(11.0f, 7.0f)
                horizontalLineTo(13.0f)
                verticalLineTo(13.0f)
                horizontalLineTo(11.0f)
                verticalLineTo(7.0f)
                close()
                moveTo(11.99f, 2.0f)
                curveTo(6.47f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
                curveTo(2.0f, 17.52f, 6.47f, 22.0f, 11.99f, 22.0f)
                curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
                curveTo(22.0f, 6.48f, 17.52f, 2.0f, 11.99f, 2.0f)
                close()
                moveTo(12.0f, 20.0f)
                curveTo(7.58f, 20.0f, 4.0f, 16.42f, 4.0f, 12.0f)
                curveTo(4.0f, 7.58f, 7.58f, 4.0f, 12.0f, 4.0f)
                curveTo(16.42f, 4.0f, 20.0f, 7.58f, 20.0f, 12.0f)
                curveTo(20.0f, 16.42f, 16.42f, 20.0f, 12.0f, 20.0f)
                close()
            }
        }
    }

    val Key: ImageVector by lazy {
        materialIcon(name = "Rounded.Key") {
            materialPath {
                moveTo(12.65f, 10.0f)
                curveTo(11.83f, 7.67f, 9.61f, 6.0f, 7.0f, 6.0f)
                curveTo(3.69f, 6.0f, 1.0f, 8.69f, 1.0f, 12.0f)
                curveTo(1.0f, 15.31f, 3.69f, 18.0f, 7.0f, 18.0f)
                curveTo(9.61f, 18.0f, 11.83f, 16.33f, 12.65f, 14.0f)
                horizontalLineTo(17.0f)
                verticalLineTo(18.0f)
                horizontalLineTo(21.0f)
                verticalLineTo(14.0f)
                horizontalLineTo(23.0f)
                verticalLineTo(10.0f)
                horizontalLineTo(12.65f)
                close()
                moveTo(7.0f, 14.0f)
                curveTo(5.9f, 14.0f, 5.0f, 13.1f, 5.0f, 12.0f)
                curveTo(5.0f, 10.9f, 5.9f, 10.0f, 7.0f, 10.0f)
                curveTo(8.1f, 10.0f, 9.0f, 10.9f, 9.0f, 12.0f)
                curveTo(9.0f, 13.1f, 8.1f, 14.0f, 7.0f, 14.0f)
                close()
            }
        }
    }

    val OpenInNew: ImageVector by lazy {
        materialIcon(name = "AutoMirrored.Rounded.OpenInNew", autoMirror = true) {
            materialPath {
                moveTo(19.0f, 19.0f)
                horizontalLineTo(5.0f)
                verticalLineTo(5.0f)
                horizontalLineTo(12.0f)
                verticalLineTo(3.0f)
                horizontalLineTo(5.0f)
                curveTo(3.89f, 3.0f, 3.0f, 3.9f, 3.0f, 5.0f)
                verticalLineTo(19.0f)
                curveTo(3.0f, 20.1f, 3.89f, 21.0f, 5.0f, 21.0f)
                horizontalLineTo(19.0f)
                curveTo(20.1f, 21.0f, 21.0f, 20.1f, 21.0f, 19.0f)
                verticalLineTo(12.0f)
                horizontalLineTo(19.0f)
                verticalLineTo(19.0f)
                close()
                moveTo(14.0f, 3.0f)
                verticalLineTo(5.0f)
                horizontalLineTo(17.59f)
                lineTo(7.76f, 14.83f)
                lineTo(9.17f, 16.24f)
                lineTo(19.0f, 6.41f)
                verticalLineTo(10.0f)
                horizontalLineTo(21.0f)
                verticalLineTo(3.0f)
                horizontalLineTo(14.0f)
                close()
            }
        }
    }

    val PlayCircle: ImageVector by lazy {
        materialIcon(name = "Rounded.PlayCircle") {
            materialPath {
                moveTo(12.0f, 2.0f)
                curveTo(6.48f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
                curveTo(2.0f, 17.52f, 6.48f, 22.0f, 12.0f, 22.0f)
                curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
                curveTo(22.0f, 6.48f, 17.52f, 2.0f, 12.0f, 2.0f)
                close()
                moveTo(9.5f, 16.5f)
                verticalLineTo(7.5f)
                lineTo(16.5f, 12.0f)
                lineTo(9.5f, 16.5f)
                close()
            }
        }
    }

    val Sync: ImageVector by lazy {
        materialIcon(name = "Rounded.Sync") {
            materialPath {
                moveTo(12.0f, 4.0f)
                verticalLineTo(1.0f)
                lineTo(8.0f, 5.0f)
                lineTo(12.0f, 9.0f)
                verticalLineTo(6.0f)
                curveTo(15.31f, 6.0f, 18.0f, 8.69f, 18.0f, 12.0f)
                curveTo(18.0f, 13.01f, 17.75f, 13.97f, 17.3f, 14.8f)
                lineTo(18.76f, 16.26f)
                curveTo(19.54f, 15.03f, 20.0f, 13.57f, 20.0f, 12.0f)
                curveTo(20.0f, 7.58f, 16.42f, 4.0f, 12.0f, 4.0f)
                close()
                moveTo(12.0f, 18.0f)
                curveTo(8.69f, 18.0f, 6.0f, 15.31f, 6.0f, 12.0f)
                curveTo(6.0f, 10.99f, 6.25f, 10.03f, 6.7f, 9.2f)
                lineTo(5.24f, 7.74f)
                curveTo(4.46f, 8.97f, 4.0f, 10.43f, 4.0f, 12.0f)
                curveTo(4.0f, 16.42f, 7.58f, 20.0f, 12.0f, 20.0f)
                verticalLineTo(23.0f)
                lineTo(16.0f, 19.0f)
                lineTo(12.0f, 15.0f)
                verticalLineTo(18.0f)
                close()
            }
        }
    }

    val UploadFile: ImageVector by lazy {
        materialIcon(name = "Rounded.UploadFile") {
            materialPath {
                moveTo(14.0f, 2.0f)
                horizontalLineTo(6.0f)
                curveTo(4.9f, 2.0f, 4.01f, 2.9f, 4.01f, 4.0f)
                lineTo(4.0f, 20.0f)
                curveTo(4.0f, 21.1f, 4.89f, 22.0f, 5.99f, 22.0f)
                horizontalLineTo(18.0f)
                curveTo(19.1f, 22.0f, 20.0f, 21.1f, 20.0f, 20.0f)
                verticalLineTo(8.0f)
                lineTo(14.0f, 2.0f)
                close()
                moveTo(18.0f, 20.0f)
                horizontalLineTo(6.0f)
                verticalLineTo(4.0f)
                horizontalLineTo(13.0f)
                verticalLineTo(9.0f)
                horizontalLineTo(18.0f)
                verticalLineTo(20.0f)
                close()
                moveTo(8.0f, 15.01f)
                lineTo(9.41f, 16.42f)
                lineTo(11.0f, 14.84f)
                verticalLineTo(19.0f)
                horizontalLineTo(13.0f)
                verticalLineTo(14.84f)
                lineTo(14.59f, 16.43f)
                lineTo(16.0f, 15.01f)
                lineTo(12.01f, 11.0f)
                lineTo(8.0f, 15.01f)
                close()
            }
        }
    }

    val Verified: ImageVector by lazy {
        materialIcon(name = "Rounded.Verified") {
            materialPath {
                moveTo(23.0f, 12.0f)
                lineTo(20.56f, 9.21f)
                lineTo(20.9f, 5.52f)
                lineTo(17.29f, 4.7f)
                lineTo(15.4f, 1.5f)
                lineTo(12.0f, 2.96f)
                lineTo(8.6f, 1.5f)
                lineTo(6.71f, 4.69f)
                lineTo(3.1f, 5.5f)
                lineTo(3.44f, 9.2f)
                lineTo(1.0f, 12.0f)
                lineTo(3.44f, 14.79f)
                lineTo(3.1f, 18.49f)
                lineTo(6.71f, 19.31f)
                lineTo(8.6f, 22.5f)
                lineTo(12.0f, 21.03f)
                lineTo(15.4f, 22.5f)
                lineTo(17.29f, 19.31f)
                lineTo(20.9f, 18.49f)
                lineTo(20.56f, 14.8f)
                lineTo(23.0f, 12.0f)
                close()
                moveTo(10.09f, 16.72f)
                lineTo(6.29f, 12.91f)
                lineTo(7.77f, 11.43f)
                lineTo(10.09f, 13.76f)
                lineTo(15.94f, 7.89f)
                lineTo(17.42f, 9.37f)
                lineTo(10.09f, 16.72f)
                close()
            }
        }
    }

    val KeyboardArrowDown: ImageVector by lazy {
        materialIcon(name = "Rounded.KeyboardArrowDown") {
            materialPath {
                moveTo(7.41f, 8.59f)
                lineTo(12.0f, 13.17f)
                lineTo(16.59f, 8.59f)
                lineTo(18.0f, 10.0f)
                lineTo(12.0f, 16.0f)
                lineTo(6.0f, 10.0f)
                lineTo(7.41f, 8.59f)
                close()
            }
        }
    }
}
