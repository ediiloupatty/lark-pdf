// Pratinjau lokal aset statis tanpa dependensi tambahan.
import { createReadStream, readFileSync, statSync } from "node:fs";
import { createServer } from "node:http";
import { dirname, extname, join, resolve, sep } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "public");
const host = "127.0.0.1";
const port = Number(process.env.PORT || 4173);
const types = {
  ".css": "text/css; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".html": "text/html; charset=utf-8",
  ".jpg": "image/jpeg",
  ".png": "image/png",
  ".svg": "image/svg+xml",
  ".webp": "image/webp",
  ".woff": "font/woff",
  ".woff2": "font/woff2",
  ".xml": "application/xml; charset=utf-8",
  ".txt": "text/plain; charset=utf-8",
};

const server = createServer((req, res) => {
  if (req.method !== "GET" && req.method !== "HEAD") {
    res.writeHead(405, { Allow: "GET, HEAD" }).end();
    return;
  }

  let pathname;
  try {
    pathname = decodeURIComponent(new URL(req.url, `http://${host}:${port}`).pathname);
  } catch {
    res.writeHead(400).end("Bad request");
    return;
  }


  // Ikuti pengalihan rute Terms yang dikerjakan terpisah dari desain beranda.
  try {
    for (const line of readFileSync(join(root, "_redirects"), "utf8").split(/\r?\n/)) {
      const [from, to, status] = line.trim().split(/\s+/);
      if (from === pathname && to && /^30[1278]$/.test(status)) {
        res.writeHead(Number(status), { Location: to }).end();
        return;
      }
    }
  } catch { /* _redirects bersifat opsional. */ }

  let file = resolve(root, "." + pathname);
  if (file !== root && !file.startsWith(root + sep)) {
    res.writeHead(403).end("Forbidden");
    return;
  }
  try {
    if (statSync(file).isDirectory()) file = join(file, "index.html");
    if (!statSync(file).isFile()) throw new Error("Not a file");
  } catch {
    res.writeHead(404, { "Content-Type": types[".html"] });
    if (req.method === "GET") createReadStream(join(root, "404.html")).pipe(res);
    else res.end();
    return;
  }

  res.writeHead(200, {
    "Content-Type": types[extname(file)] || "application/octet-stream",
    "Cache-Control": "no-store",
  });
  if (req.method === "HEAD") res.end();
  else createReadStream(file).pipe(res);
});

server.on("error", (error) => {
  if (error.code === "EADDRINUSE") {
    console.error(`Port ${port} sudah dipakai. Buka http://${host}:${port}/ atau pilih port lain melalui variabel PORT.`);
  } else {
    console.error(`Server pratinjau gagal: ${error.message}`);
  }
  process.exitCode = 1;
});

server.listen(port, host, () => {
  console.log(`Pratinjau lokal: http://${host}:${port}/`);
  console.log("Tekan Ctrl+C untuk menghentikan server.");
});
