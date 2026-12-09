#!/usr/bin/env python3
"""Local synthetic type-1 TVBox source for emulator acceptance only."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs
import argparse
import json
import time
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--port', type=int, default=28765)
parser.add_argument('--state-dir', type=Path, required=True,
                    help='Directory containing optional t5-mode, t5-slow and t5-empty-config flags')
args = parser.parse_args()
HOST = f'http://10.0.2.2:{args.port}'
VIDEO = Path(__file__).with_name('fixture.mp4').read_bytes()

class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        url = urlparse(self.path)
        if url.path == '/fixture.mp4':
            start, end = 0, len(VIDEO)-1
            range_header = self.headers.get('Range', '')
            if range_header.startswith('bytes='):
                left, _, right = range_header[6:].partition('-')
                start = int(left or '0')
                end = min(int(right) if right else end, end)
                self.send_response(206)
                self.send_header('Content-Range', f'bytes {start}-{end}/{len(VIDEO)}')
            else:
                self.send_response(200)
            self.send_header('Content-Type', 'video/mp4')
            self.send_header('Accept-Ranges', 'bytes')
            self.send_header('Content-Length', str(end-start+1))
            self.end_headers()
            self.wfile.write(VIDEO[start:end+1])
            return
        if url.path == '/config.json':
            if (args.state_dir / 't5-slow').exists(): time.sleep(6)
            result = {'sites': [{'key':'fixture_a','name':'本地测试源甲','type':1,'api':HOST+'/api/a','searchable':1,'quickSearch':1}, {'key':'fixture_b','name':'本地测试源乙','type':1,'api':HOST+'/api/b','searchable':1,'quickSearch':1}]}
            if (args.state_dir / 't5-empty-config').exists(): result = {'sites': []}
        elif url.path.startswith('/api/'):
            query = parse_qs(url.query)
            modefile = args.state_dir / 't5-mode'
            mode = modefile.read_text().strip() if modefile.exists() else ''
            if url.path.endswith('/b') and 'wd' in query and mode == 'fail':
                self.send_error(503, 'injected source failure')
                return
            source = '甲' if url.path.endswith('/a') else '乙'
            videos = [{'vod_id':str(i), 'vod_name':f'测试影片{source}{i:02}', 'vod_pic':'', 'vod_remarks':f'第{i}集', 'vod_year':'2026', 'vod_area':'本地', 'vod_content':'受控测试内容', 'vod_play_from':'fixture', 'vod_play_url':f'第一集${HOST}/fixture.mp4#第二集${HOST}/fixture.mp4'} for i in range(1, 17)]
            if 'ids' in query:
                ids = set(query['ids'][0].split(','))
                videos = [v for v in videos if v['vod_id'] in ids]
            if url.path.endswith('/b') and 'wd' in query and mode == 'empty': videos = []
            result = {'class':[{'type_id':'1','type_name':'电影'},{'type_id':'2','type_name':'剧集'}], 'page':1,'pagecount':1,'limit':20,'total':len(videos),'list':videos}
        else:
            self.send_error(404)
            return
        data = json.dumps(result, ensure_ascii=False).encode('utf-8')
        self.send_response(200)
        self.send_header('Content-Type','application/json; charset=utf-8')
        self.send_header('Content-Length',str(len(data)))
        self.end_headers()
        self.wfile.write(data)

ThreadingHTTPServer(('127.0.0.1', args.port), Handler).serve_forever()
