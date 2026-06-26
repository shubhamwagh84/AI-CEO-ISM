import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const distDir = path.join(__dirname, 'dist');
const port = Number(process.env.PORT || 5173);
const backend = process.env.BACKEND_URL || 'http://127.0.0.1:8090';

const contentTypes = new Map([
  ['.html', 'text/html; charset=utf-8'],
  ['.js', 'text/javascript; charset=utf-8'],
  ['.css', 'text/css; charset=utf-8'],
  ['.json', 'application/json; charset=utf-8'],
  ['.svg', 'image/svg+xml'],
  ['.png', 'image/png'],
  ['.jpg', 'image/jpeg'],
  ['.jpeg', 'image/jpeg'],
  ['.ico', 'image/x-icon'],
]);

function sendFile(res, filePath) {
  fs.readFile(filePath, (error, data) => {
    if (error) {
      res.writeHead(404);
      res.end('Not found');
      return;
    }
    res.writeHead(200, {
      'content-type': contentTypes.get(path.extname(filePath)) || 'application/octet-stream',
    });
    res.end(data);
  });
}

function proxyApi(req, res) {
  const target = new URL(req.url, backend);
  const proxyReq = http.request(
    target,
    {
      method: req.method,
      headers: {
        ...req.headers,
        host: target.host,
      },
    },
    (proxyRes) => {
      res.writeHead(proxyRes.statusCode || 502, proxyRes.headers);
      proxyRes.pipe(res);
    },
  );

  proxyReq.on('error', (error) => {
    res.writeHead(502, { 'content-type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify({ error: 'Backend proxy failed', message: error.message }));
  });

  req.pipe(proxyReq);
}

http
  .createServer((req, res) => {
    if (req.url?.startsWith('/api/')) {
      proxyApi(req, res);
      return;
    }

    const urlPath = decodeURIComponent((req.url || '/').split('?')[0]);
    const requested = path.normalize(path.join(distDir, urlPath));
    if (!requested.startsWith(distDir)) {
      res.writeHead(403);
      res.end('Forbidden');
      return;
    }

    const filePath = fs.existsSync(requested) && fs.statSync(requested).isFile()
      ? requested
      : path.join(distDir, 'index.html');
    sendFile(res, filePath);
  })
  .listen(port, '0.0.0.0', () => {
    console.log(`AI CEO ISM frontend ready at http://127.0.0.1:${port}`);
  });
