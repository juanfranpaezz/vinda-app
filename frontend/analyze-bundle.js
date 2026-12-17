/**
 * Script para analizar el tamaño del bundle
 * Ejecutar después de: npm run build
 */

import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const distPath = path.join(__dirname, 'dist', 'assets');

function formatBytes(bytes) {
  if (bytes === 0) return '0 Bytes';
  const k = 1024;
  const sizes = ['Bytes', 'KB', 'MB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return Math.round((bytes / Math.pow(k, i)) * 100) / 100 + ' ' + sizes[i];
}

function analyzeBundle() {
  if (!fs.existsSync(distPath)) {
    console.error('ERROR: No se encontro la carpeta dist/assets. Ejecuta "npm run build" primero.');
    process.exit(1);
  }

  const files = fs.readdirSync(distPath);
  
  const jsFiles = files.filter(f => f.endsWith('.js'));
  const cssFiles = files.filter(f => f.endsWith('.css'));
  
  console.log('\nANALISIS DE BUNDLE SIZE\n');
  console.log('═'.repeat(60));
  
  // Analizar archivos JS
  console.log('\nArchivos JavaScript:');
  console.log('-'.repeat(60));
  
  let totalJsSize = 0;
  const jsStats = jsFiles.map(file => {
    const filePath = path.join(distPath, file);
    const stats = fs.statSync(filePath);
    totalJsSize += stats.size;
    return { name: file, size: stats.size };
  }).sort((a, b) => b.size - a.size);
  
  jsStats.forEach(({ name, size }) => {
    const sizeStr = formatBytes(size).padStart(10);
    const type = name.includes('vendor') ? '[Vendor]' :
                 name.includes('index') ? '[Main]  ' : '[Chunk] ';
    console.log(`${type} ${sizeStr}  ${name}`);
  });
  
  // Analizar archivos CSS
  console.log('\nArchivos CSS:');
  console.log('-'.repeat(60));
  
  let totalCssSize = 0;
  const cssStats = cssFiles.map(file => {
    const filePath = path.join(distPath, file);
    const stats = fs.statSync(filePath);
    totalCssSize += stats.size;
    return { name: file, size: stats.size };
  }).sort((a, b) => b.size - a.size);
  
  cssStats.forEach(({ name, size }) => {
    const sizeStr = formatBytes(size).padStart(10);
    console.log(`[Styles] ${sizeStr}  ${name}`);
  });
  
  // Resumen
  console.log('\nRESUMEN:');
  console.log('═'.repeat(60));
  console.log(`Total JavaScript: ${formatBytes(totalJsSize)}`);
  console.log(`Total CSS:        ${formatBytes(totalCssSize)}`);
  console.log(`Total Assets:     ${formatBytes(totalJsSize + totalCssSize)}`);
  console.log(`Archivos JS:      ${jsFiles.length}`);
  console.log(`Archivos CSS:     ${cssFiles.length}`);
  
  // Recomendaciones
  console.log('\nRECOMENDACIONES:');
  console.log('═'.repeat(60));
  
  const largeFiles = jsStats.filter(f => f.size > 200 * 1024); // > 200KB
  if (largeFiles.length > 0) {
    console.log('WARN: Archivos grandes detectados (>200KB):');
    largeFiles.forEach(f => {
      console.log(`   - ${f.name}: ${formatBytes(f.size)}`);
    });
    console.log('   Considera dividir estos chunks o usar lazy loading.');
  } else {
    console.log('OK: Todos los chunks estan en tamano optimo (<200KB)');
  }
  
  if (totalJsSize > 1024 * 1024) { // > 1MB
    console.log('WARN: Bundle JS total >1MB. Considera:');
    console.log('   - Revisar dependencias no utilizadas');
    console.log('   - Implementar más code splitting');
    console.log('   - Usar imports dinámicos para features opcionales');
  } else {
    console.log('OK: Tamano total de JS es aceptable (<1MB)');
  }
  
  console.log('\n');
}

analyzeBundle();

