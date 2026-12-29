import process from 'node:process';

const backendUrl = URL.parse(process.env.EVENTHUB_BACKEND_ORIGIN?.trim() || '');

if (!backendUrl || backendUrl.protocol !== 'https:' || backendUrl.href !== backendUrl.origin + '/') {
  throw new Error('Set EVENTHUB_BACKEND_ORIGIN to the HTTPS origin of the EventHub backend, without a path.');
}

export const config = {
  framework: 'vite',
  outputDirectory: 'dist',
  rewrites: [
    { source: '/api/:path*', destination: `${backendUrl.origin}/api/:path*` },
    { source: '/:path*', destination: '/index.html' },
  ],
};
