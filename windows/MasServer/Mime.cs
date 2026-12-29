using System;
using System.IO;

namespace MasServer
{
    public static class Mime
    {
        public static string For(string path)
        {
            string ext = (Path.GetExtension(path) ?? "").ToLowerInvariant();
            switch (ext)
            {
                case ".html": case ".htm": return "text/html; charset=utf-8";
                case ".css": return "text/css; charset=utf-8";
                case ".js": case ".mjs": return "text/javascript; charset=utf-8";
                case ".json": return "application/json; charset=utf-8";
                case ".xml": return "text/xml; charset=utf-8";
                case ".txt": return "text/plain; charset=utf-8";
                case ".svg": return "image/svg+xml";
                case ".png": return "image/png";
                case ".jpg": case ".jpeg": return "image/jpeg";
                case ".gif": return "image/gif";
                case ".webp": return "image/webp";
                case ".avif": return "image/avif";
                case ".ico": return "image/x-icon";
                case ".mp4": case ".m4v": return "video/mp4";
                case ".webm": return "video/webm";
                case ".mkv": return "video/x-matroska";
                case ".mov": return "video/quicktime";
                case ".mp3": return "audio/mpeg";
                case ".m4a": case ".aac": return "audio/mp4";
                case ".wav": return "audio/wav";
                case ".ogg": case ".oga": return "audio/ogg";
                case ".pdf": return "application/pdf";
                case ".zip": return "application/zip";
                case ".woff": return "font/woff";
                case ".woff2": return "font/woff2";
                case ".ttf": return "font/ttf";
                case ".wasm": return "application/wasm";
                default: return "application/octet-stream";
            }
        }

        public static string Kind(string path)
        {
            string ext = (Path.GetExtension(path) ?? "").ToLowerInvariant();
            if (ext == ".mp4" || ext == ".webm" || ext == ".mkv" || ext == ".mov" || ext == ".m4v" || ext == ".avi") return "video";
            if (ext == ".mp3" || ext == ".m4a" || ext == ".wav" || ext == ".ogg" || ext == ".aac" || ext == ".opus") return "audio";
            if (ext == ".png" || ext == ".jpg" || ext == ".jpeg" || ext == ".gif" || ext == ".webp" || ext == ".avif" || ext == ".bmp") return "image";
            if (ext == ".pdf") return "pdf";
            if (ext == ".html" || ext == ".htm" || ext == ".css" || ext == ".js") return "web";
            return "file";
        }

        public static string KindLabel(string path)
        {
            switch (Kind(path))
            {
                case "video": return "فيديو";
                case "audio": return "صوت";
                case "image": return "صورة";
                case "pdf": return "PDF";
                case "web": return "موقع";
                default: return "ملف";
            }
        }

        public static string Size(long bytes)
        {
            if (bytes < 1024) return bytes + " بايت";
            double kb = bytes / 1024.0;
            if (kb < 1024) return Math.Round(kb) + " كيلوبايت";
            double mb = kb / 1024.0;
            if (mb < 1024) return Math.Round(mb, 1) + " ميجابايت";
            return Math.Round(mb / 1024.0, 2) + " جيجابايت";
        }
    }
}
