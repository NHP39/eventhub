
import process from 'node:process';

const backendOrigin = (
  process.env.EVENTHUB_BACKEND_ORIGIN || ''
).trim().replace(/\/+$/, '');

export const config = {
  framework: 'vite',
  buildCommand: 'npm run build',
  outputDirectory: 'dist',
  installCommand: 'npm ci',
  rewrites: [
    ...(backendOrigin
      ? [{
          source: '/api/:path*',
          destination: `${backendOrigin}/api/:path*`,
        }]
      : []),
    {
      source: '/:path((?!api/|api$).*)',
      destination: '/index.html',
    },
  ],
};
