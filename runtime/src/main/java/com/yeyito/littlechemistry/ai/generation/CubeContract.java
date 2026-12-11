package com.yeyito.littlechemistry.ai.generation;

/** {@code reference/contracts/cube.md}: checking and viewing a result's models and textures with the cube tool. */
final class CubeContract {
	static final String PATH = "reference/contracts/cube.md";

	private static final String TEXT = """
			# cube: check models and textures like Minecraft reads them

			`preview` writes what your result draws to `preview/cube/` as a resource pack (namespace `little_chemistry`):
			the block model (element numbers are your model's elements counted from 0), each `visual` state as a
			`visual=<name>` blockstate variant, each assembly cell as `<id>_<variant>_c<cell>` plus a scene file placing
			the cells, the block item, or the flat item icon. When the host has cube, `preview` also returns:
			- `cube.problems` (`cube check`): anything the game would draw wrong. Fix every one.
			- `cube.lintFlags` (`cube lint`): faces off vanilla's 16 texture pixels per block and textures outside
			  vanilla's style numbers. Fix the face scale unless the part is deliberately a miniature; a style flag is
			  a prompt to look again (flat fill, static-like speckle, too many colours, baked shading).
			- `modelRepairs`: flickering coplanar faces and stretched uvs that verify fixes by itself in what the game
			  draws (a face moved 0.1 px, a uv re-cropped at 16 px per block). Avoid them in the first place: a part
			  sitting on another stops 0.1 px short or proud of its plane, and a small face takes a small uv region
			  of a texture painted for it, not the whole picture squeezed in. A squeezed picture is not re-cropped
			  when the crop would keep under half of it: it stays in `cube.problems` for you to fix.

			Run more of it yourself in the shell with the `cube.command` preview prints (no server needed; read
			`cube brief` and `cube -h` once):
			```
			CUBE="<cube.command path> run --project preview/cube"
			$CUBE zfight                                  # after: show block little_chemistry:<id>
			printf 'show block little_chemistry:<id>\\nlight on\\ncamera frame 35 25\\nrender preview/cube-view.png 640 640\\n' | $CUBE
			printf 'scene load preview/cube/scene_<id>_<variant>.txt\\nshow scene\\ncamera frame 35 25\\nrender preview/v.png 800 600\\n' | $CUBE
			$CUBE render states preview/states.png little_chemistry:<id>  # every visual state side by side
			$CUBE render item preview/items.png little_chemistry:<id>,minecraft:iron_axe   # beside a vanilla item
			$CUBE texture stats little_chemistry:block/<id>/<texture>    # style numbers + nearest vanilla textures
			$CUBE texture palette minecraft:block/copper_block            # a vanilla ramp to borrow
			```
			Use a vanilla reference beside yours (a scene with `scene add 1 0 0 block minecraft:anvil`) and judge it at
			eye height. Edits belong in your factory and PNGs: preview rewrites `preview/cube/` every time.
			""";

	private CubeContract() {
	}

	static GenerationContracts.Contract document() {
		return new GenerationContracts.Contract(PATH, TEXT);
	}
}
