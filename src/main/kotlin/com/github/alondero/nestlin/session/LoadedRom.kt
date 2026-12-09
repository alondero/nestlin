package com.github.alondero.nestlin.session

import com.github.alondero.nestlin.gamepak.GamePak
import java.nio.file.Path

data class LoadedRom(val gamePak: GamePak, val sourcePath: Path?)
