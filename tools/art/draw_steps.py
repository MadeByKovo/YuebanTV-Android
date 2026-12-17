"""Render original instructional diagrams using public step labels, with no screenshot inputs."""
import argparse
import base64
import io
import json
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
# Each row follows the existing operation from its entry through the selected action.
ROUTES = {
    'access': ('辅助功能', '已安装的应用', '悦伴手机遥控'),
    'access-1': ('悦伴手机遥控', '服务开关', '开启服务'),
    'access-2': ('权限提示', '核对服务名称', '允许'),
    'launcher': ('默认应用', '主屏幕应用', '悦伴'),
    'source': ('用户自行安装', '兼容的 Shizuku', '返回悦伴检测'),
    'folder': ('选择游戏目录', '核对当前路径', '使用此文件夹'),
    'folder-Documents': ('文件选择器', '设备存储', 'Documents'),
    'folder-confirm': ('目录访问请求', '核对文件夹名称', '允许'),
    'restricted-title': ('悦伴应用信息', '右上角菜单', '允许受限设置'),
    'developer': ('软件信息', '连点编译编号七次', '开发者选项'),
    'wireless-toggle': ('开发者选项', '无线调试', '开启'),
    'pair-dialog-open': ('无线调试', '使用配对码配对', '保持弹窗打开'),
    'pair-dialog': ('查看配对弹窗', '填写端口及六位码', '开始配对'),
    'start-1': ('同一局域网', '扫描主机二维码', '查看连接状态'),
    'personal-1': ('主机设置', '界面风格', '选择喜欢的风格'),
}

def diagram(key, size, font):
    width, height = size
    im = Image.new('RGB',size,'#eff5f2')
    draw = ImageDraw.Draw(im)
    steps = ROUTES[key]
    small = height < 170 or width < 260
    if small:
        text = steps[-1]
        f = ImageFont.truetype(font, max(10,min(height*53//100, int(width*.77/len(text)))))
        draw.rounded_rectangle((1,1,width-2,height-2),max(3,height//6),fill='#16483f')
        draw.ellipse((width*.04,height*.43,width*.04+height*.13,height*.56),fill='#9fe3bf')
        draw.text((width*.54,height*.47),text,font=f,anchor='mm',fill='white')
        return im
    pad = int(min(width,height)*.07)
    x = pad
    draw.text((x,pad), '操作图解',font=ImageFont.truetype(font,max(14,min(width//20,height//13))),fill='#29594c')
    top = pad+height*.15
    row = (height-top-pad)/3
    for i,title in enumerate(steps):
        cy = int(top+row*(i+.5))
        r = int(min(row*.22,width*.046))
        if i<2:
            draw.line((x+r,cy,x+r,cy+row),fill='#92b7a7',width=max(2,r//7))
        draw.ellipse((x,cy-r,x+2*r,cy+r),fill='#216459')
        draw.text((x+r,cy),str(i+1),fill='white',font=ImageFont.truetype(font,max(10,r)),anchor='mm')
        left=x+3*r
        draw.rounded_rectangle((left,cy-row*.36,width-pad,cy+row*.36),max(5,r//2),
                               fill='#d8eae1' if i<2 else '#16483f')
        fs=int(min(row*.37,(width-pad-left)*.86/len(title)))
        draw.text((left+r*.6,cy),title,font=ImageFont.truetype(font,max(10,fs)),
                  anchor='lm',fill='#183c33' if i<2 else 'white')
    return im

def main():
    ap=argparse.ArgumentParser(); ap.add_argument('font'); args=ap.parse_args()
    slots=json.loads((ROOT/'tools/art/slots.json').read_text())['guide']
    data={'samsung':{'sdk':37,'images':{}},'android':{'sdk':35,'images':{}},
          'diagram':{'images':{}},'guide':{'images':{},'sources':{}}}
    for slot,(w,h,_) in slots.items():
        group,key=slot.split('/')
        buf=io.BytesIO(); diagram(key,(w,h),args.font).save(buf,'PNG')
        data[group]['images'][key]='data:image/png;base64,'+base64.b64encode(buf.getvalue()).decode()
        if group=='guide':
            # Both keys were WebKit examples suppressed by the original renderer.
            hidden=key in {'start-1','personal-1'}
            data[group]['sources'][key]='悦伴原创示意图 · 示例状态' if hidden else '悦伴原创操作图解 · 非实机截图'
    (ROOT/'app/src/main/assets/remote-guide-images.json').write_text(json.dumps(data,ensure_ascii=False,separators=(',',':'))+'\n')
if __name__=='__main__': main()
