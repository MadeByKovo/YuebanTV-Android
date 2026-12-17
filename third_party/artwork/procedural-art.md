# 悦伴 TV · 三星手机版的原创绘图素材

以下四张图由项目的 [Python 绘图程序](../../tools/art/generate_art.py) 生成。海岸、旧式电视外壳和法斗形象均从几何轮廓、颜色、光照和程序噪声绘制。生成器的输入包括仓库随附的宠物帧位置参数，不读取旧位图或外部图片。四图随本仓库根目录的许可证分发。

| 相对于 app/src/main 的文件 | 格式和尺寸 | 用途及生成方法 | SHA-256 |
| --- | --- | --- | --- |
| res/drawable-nodpi/coast_dawn.png | RGB PNG，1536×1024 | 静态首页壁纸。新绘晨光、海面波纹、远岬和近岸剪影，使用固定随机种子生成噪声。 | a4b4bc155a90cf56398de38f33b3de9b51119ab7fc2cc27050547c31e6f88c40 |
| assets/classic-crt.webp | RGB 无损 WebP，612×363 | 经典游戏页电视框。自行绘制机壳、旋钮、透视屏幕和扬声器，屏幕四角与 ClassicCrt 绘制坐标相合。 | d585e1df583ae5c1316d9ecc11171b44827adf8c37da9a47062de2cd86c253be |
| res/drawable-nodpi/flippet_fawn_atlas.png | RGBA PNG，1254×1254 | 法斗动作 0–15。站立、眨眼、转头、休息、开心、步行、进食及玩球。食盆和球在对应帧内单独绘制。 | cfab9c452e68fc816ccb1809f0226de7f21b5eb9a971c4d964c646c0af0304cd |
| res/drawable-nodpi/flippet_motion_atlas.png | RGBA PNG，1254×1254 | 法斗动作 16–31。八帧步行周期、四帧起步、四帧蜷卧，沿用同一套绘图轮廓。 | 9b5cd22ac3c1af587e37096936a3966015dcc3727448ded0955a053e0787e438 |

## 复现与检查

在项目根目录执行 `python3 tools/art/generate_art.py`。参考环境为 Python 3.12.14、NumPy 2.3.5、Pillow 13.0.0、libwebp 1.6.0。固定种子和相同软件版本的两次独立输出具有相同 SHA-256。

宠物图每张从左至右、从上至下排成 4×4。第 i 条切线为整数向下取整的 i×1254/4；实际单格为 313 或 314 像素。程序读取 [帧参数](../../app/src/main/resources/flippet/fawn-v4.properties)，逐格检查边界与着地线。32 帧解码后的图像均互不相同。以透明度大于 80 的最下界测量，着地线最大偏差为 1.12 像素，各帧完全透明的像素占 76.65%–88.74%。

ClassicCrt 的屏幕四角按原视角保留为 (246,56)、(479,30)、(479,228)、(246,237)。屏幕内四角附近和中央共五点均为预留给运行时叠图的深色 (15,22,31)。


## 普通版自建素材

普通版另外提供可编辑的[柜体、卡带及分层绘图](../../tools/art/draw_deck.py)、[操作向导绘图](../../tools/art/draw_steps.py)与[槽位尺寸](../../tools/art/slots.json)。原创绘图程序与其本项目原创输出采用根目录 Apache-2.0 许可。向导使用几何图形与操作文字，不采样第三方截图。向导字形使用 Adobe Source Han Sans SC Regular 2.004R，字体 SHA-256 为 `84bbd4ace91d327b3ad1a581c688196278a4e41308520176f419180064e4af2b`。制作环境使用的原字体通过其 [上游项目](https://github.com/adobe-fonts/source-han-sans) 取得，许可见 [SIL OFL](SourceHanSans-LICENSE.txt)。运行两个绘图程序时传入该 OTF 文件的路径。
