'use strict';
const fs=require('node:fs');
// Windows PowerShell redirects native output as UTF-16LE with a BOM.
// PowerShell 7 and the game resources normally use UTF-8.
module.exports=function readText(file){
    const data=fs.readFileSync(file);
    const encoding=data[0]===0xff && data[1]===0xfe ? 'utf16le':'utf8';
    return data.toString(encoding).replace(/^\uFEFF/,'');
};
