"""Reproducible host video proof: synthetic I420 MP4 -> real Java transform -> silent MP4 -> independent decode.
No Android runtime claim, external content, or network. Requires ffmpeg/ffprobe and compiled MediaPixelFixture."""
from pathlib import Path
import argparse, hashlib, json, subprocess, os

def run(*args):
    subprocess.run(list(map(str,args)),check=True,stdout=subprocess.DEVNULL)

def sha(p):
    h=hashlib.sha256()
    with p.open("rb") as f:
        for b in iter(lambda:f.read(65536),b""):h.update(b)
    return h.hexdigest()

def make_frame(t,w=320,h=180):
    planes=[]
    for c in range(3):
        div=1 if c==0 else 2
        plane=bytearray()
        for y in range(h//div):
            for x in range(w//div):
                xx=x*div; yy=y*div
                if t<48: color=(81,90,240)  # red excluded start
                elif t>=168: color=(41,240,110) # blue excluded end
                elif xx<80: color=(81,90,240) # red side marker
                elif xx>=240: color=(41,240,110) # blue side marker
                elif 132<=xx<188 and 18<=yy<48: color=(205,128,128) # highlight patch
                else: color=(150,90,125)
                plane.append(color[c])
        planes.append(plane)
    return b"".join(planes)

def probe(p):
    result=subprocess.check_output(["ffprobe","-v","error","-show_streams","-show_format","-of","json",str(p)])
    return json.loads(result)

def verify_encoded(p,raw,crop):
    m=probe(p)
    assert len([x for x in m["streams"] if x["codec_type"]=="audio"])==0
    videos=[x for x in m["streams"] if x["codec_type"]=="video"]
    assert len(videos)==1
    v=videos[0];w,h=v["width"],v["height"];assert(w,h)==(288,512)
    assert abs(float(m["format"]["duration"])-5)<0.12
    run("ffmpeg","-y","-v","error","-i",p,"-an","-f","rawvideo","-pix_fmt","yuv420p",raw)
    data=raw.read_bytes();framebytes=w*h*3//2;assert len(data)==120*framebytes
    def at(frame,plane,x,y):
        div=1 if plane==0 else 2
        offset=(0,w*h,w*h+w*h//4)[plane]
        return data[frame*framebytes+offset+y*(w//div)+x]
    for f in range(120):
        for pl,xy,target in [(0,(144,256),133),(1,(72,128),86),(2,(72,128),118)]:
            assert abs(at(f,pl,*xy)-target)<=5,(f,pl,at(f,pl,*xy),target)
        if crop:
            # both frame edges in the central crop are interior rather than red/blue.
            assert abs(at(f,0,8,256)-133)<=5 and abs(at(f,0,280,256)-133)<=5
            assert abs(at(f,2,4,128)-118)<=5 and abs(at(f,1,140,128)-86)<=5
        else:
            assert at(f,0,144,10)<=22 and abs(at(f,1,72,5)-128)<=5
            assert at(f,2,4,128)>180 and at(f,1,140,128)>180 # preserved red/blue edges after fit
    highlight_y=80 if crop else 200
    assert abs(at(0,0,144,highlight_y)-190)<=6,at(0,0,144,highlight_y)
    assert abs(at(0,1,72,highlight_y//2)-119)<=5 and abs(at(0,2,72,highlight_y//2)-133)<=5
    # Independently scan expected bottom caption band for white glyph pixels and neutral chroma.
    # Caption mask lies within y=446..480 in 288x512 frames.
    first=sum(at(0,0,x,y)>195 for x in range(70,220) for y in range(446,480))
    last=sum(at(119,0,x,y)>195 for x in range(70,220) for y in range(446,480))
    assert first>150 and last>150,(first,last)
    return {"dimensions":[w,h],"duration_s":float(m["format"]["duration"]),"audio_tracks":0,"decoded_frames":120,
            "center_grade_all_frames":True,"excluded_temporal_markers":True,
            "crop_excluded_side_markers":True if crop else None,"fit_preserved_edges_and_black_bars":True if not crop else None,
            "warm_highlight_probe":True,"caption_white_pixels_first_last":[first,last]}

def main():
    a=argparse.ArgumentParser()
    a.add_argument("--classes",required=True,type=Path)
    a.add_argument("--output",required=True,type=Path)
    args=a.parse_args();o=args.output;o.mkdir(parents=True,exist_ok=True)
    source_raw=o/"synthetic_original.yuv"; source=o/"synthetic_original_with_silent_track.mp4"; decoded=o/"source_decoded.yuv"
    with source_raw.open("wb") as f:
        # Generate three static time segments only, without external footage.
        red,middle,blue=[make_frame(t) for t in (0,48,168)]
        for i in range(240):f.write(red if i<48 else middle if i<168 else blue)
    run("ffmpeg","-y","-v","error","-f","rawvideo","-pixel_format","yuv420p","-video_size","320x180","-framerate","24","-i",source_raw,
        "-f","lavfi","-i","anullsrc=r=48000:cl=mono","-t","10","-c:v","libx264","-preset","ultrafast","-crf","12","-color_range","tv","-c:a","aac",source)
    before=sha(source)
    info=probe(source);assert sorted(x["codec_type"] for x in info["streams"])==["audio","video"]
    run("ffmpeg","-y","-v","error","-i",source,"-an","-f","rawvideo","-pix_fmt","yuv420p",decoded)
    results={}
    for mode in ("crop","fit"):
        transformed=o/(mode+"_real_java.yuv");output=o/(mode+"_trimmed_graded_caption.mp4")
        run("java","-cp",args.classes,"com.vijay.joyride.MediaPixelFixture",decoded,transformed,mode)
        run("ffmpeg","-y","-v","error","-f","rawvideo","-pixel_format","yuv420p","-video_size","288x512","-framerate","24","-i",transformed,
            "-an","-c:v","libx264","-preset","ultrafast","-crf","12","-color_range","tv",output)
        results[mode]=verify_encoded(output,o/(mode+"_independent_decode.yuv"),mode=="crop")
        results[mode]["sha256"]=sha(output)
    assert before==sha(source)
    report={"status":"HOST PASS — real Java pixel transform plus independent ffmpeg encode/decode; NOT Android MediaCodec/SAF or HONOR runtime",
            "input_audio_tracks":1,"input_sha256_unchanged":before,"results":results}
    (o/"media_pixel_host_report.json").write_text(json.dumps(report,indent=2)+"\n")
    print(json.dumps(report,indent=2))
if __name__=="__main__":main()
