# 游戏名称索引与版权声明 · Game title index and attribution

悦伴 286 沿用 190 号索引 · YuebanTV 286 uses the same index as build 190 · [English](#english) · [校验值 / Checksums](#checksums)

## 中文

悦伴使用 [TitleDB](https://github.com/blawar/titledb) 的游戏编号、名称、别名和类型，在本机识别用户自行导入的游戏文件。索引包含 21,021 个基础游戏编号。它不提供游戏本体、密钥、封面、横幅、简介或资源下载链接。

**版权与许可**　TitleDB © 2019 Blake Warner，采用 [MIT 许可](game-title-index-LICENSE.txt)。复制或分发受该许可约束的内容或其实质部分时，请一并保留原版权声明和许可全文。悦伴的 Apache 2.0 许可仅适用于项目有权按该许可发布的内容。

游戏名称、商标及相关素材的权利归各自权利人所有。列出名称仅为识别游戏，不表示悦伴与游戏开发商、发行商或平台存在合作关系或获得其背书。TitleDB 的许可不授予第三方商标、游戏本体或美术素材的使用权。

**来源与处理**　项目记录的取数日期为 2026 年 10 月 31 日。用下列[上游修订](https://github.com/blawar/titledb/tree/d424690446eec6f4484209b9a1c067c7f7511398)可以逐字节重建 190 号索引。

1. 依次读取美区英文 `US.en.json` 与港区中文 `HK.zh.json`，按基础游戏编号筛选，排除空名称、试玩记录和名称中含有 Switch 2 的条目。
2. 同一编号下的 `name` 按出现顺序去重形成别名。最后一条有效记录的 `name` 和 `category` 分别用于显示名称和类型。
3. 索引随 APK 提供，源码附件不含整张表。[构建说明](../../BUILDING.md)列出了本地输入要求。

## English

Yueban uses game IDs, titles, aliases and genres from [TitleDB](https://github.com/blawar/titledb) to identify files that users import on their own devices. The index covers 21,021 base-game IDs. It contains no game binaries, encryption keys, cover art, banners, descriptions or download links.

**Copyright and licensing.** TitleDB © 2019 Blake Warner. The [MIT License](game-title-index-LICENSE.txt) requires that copies or substantial portions of the covered material retain the original copyright and permission notices. Yueban’s Apache 2.0 license applies only to material the project is authorized to license under those terms.

Rights in game names, trademarks and related materials remain with their respective owners. Names identify games and do not imply affiliation with or endorsement by developers, publishers or platform owners. The TitleDB license grants no rights to third-party trademarks, games or artwork.

**Source and processing.** The recorded retrieval date is October 31, 2026. The [upstream revision](https://github.com/blawar/titledb/tree/d424690446eec6f4484209b9a1c067c7f7511398) below reproduces the build 190 index byte for byte.

1. Process `US.en.json` followed by `HK.zh.json`. Keep base-game IDs and skip empty names, demos and names containing Switch 2.
2. For each ID, collect unique names in encounter order as aliases. Use the last qualifying record’s `name` and `category` for the display title and genre.
3. The APK includes the index. The release source ZIP omits the table. See the [build instructions](../../BUILDING.md) for local inputs.

## Checksums

[TitleDB revision](https://github.com/blawar/titledb/commit/d424690446eec6f4484209b9a1c067c7f7511398) `d424690446eec6f4484209b9a1c067c7f7511398` · [Upstream MIT license](https://github.com/blawar/titledb/blob/d424690446eec6f4484209b9a1c067c7f7511398/LICENSE)

| 文件 / File | SHA-256 |
|---|---|
| [US.en.json](https://github.com/blawar/titledb/blob/d424690446eec6f4484209b9a1c067c7f7511398/US.en.json) | `667645107c6ca9afc7828e2a1d5a82c044dc786a8022975081b6afb341e646e3` |
| [HK.zh.json](https://github.com/blawar/titledb/blob/d424690446eec6f4484209b9a1c067c7f7511398/HK.zh.json) | `76b92e04bc53c0beb490eed9f5ab30916747d408c3a4b9b3c1d893e7f763035f` |
| APK · `assets/game-title-index.json` | `1cf38dd9d01dbfbfbbcd8e4052b0e191fb11f2fc5a3c623b3c5078e6cd78a68a` |
| APK · `assets/game-title-index-LICENSE.txt` | `55995f3a0fca47c7410c70764c5d99d237b8765551b2fd2f09d94736b87b6e45` |
