package dev.xhue.geyserheadfixer.extension;

import java.lang.reflect.*;
import java.util.*;

final class StockReflect {
    private StockReflect(){}
    static void require(boolean condition,String text){if(!condition)throw new IllegalStateException(text);}
    static Object call(Object target,String name)throws Exception{return invoke(target,name,new Class<?>[0]);}
    static Object invoke(Object target,String name,Class<?>[] types,Object... args)throws Exception{
        Method m=target.getClass().getMethod(name,types);
        if(!m.canAccess(target)&&!m.trySetAccessible())throw new IllegalAccessException(name);
        try{return m.invoke(target,args);}catch(InvocationTargetException e){if(e.getCause() instanceof Exception x)throw x;if(e.getCause() instanceof Error x)throw x;throw e;}
    }
    static Field fieldOf(Class<?> c,String name)throws Exception{
        for(Class<?> type=c;type!=null;type=type.getSuperclass())try{
            Field f=type.getDeclaredField(name);if(!f.trySetAccessible())throw new IllegalAccessException(name);return f;
        }catch(NoSuchFieldException ignored){}
        throw new NoSuchFieldException(name);
    }
    static Object field(Object o,String name)throws Exception{return fieldOf(o.getClass(),name).get(o);}
    static void setField(Object o,String name,Object v)throws Exception{fieldOf(o.getClass(),name).set(o,v);}
    @SuppressWarnings("unchecked") static Map<Object,Object> map(Object o){
        require(o instanceof Map<?,?>,"expected registry map");return (Map<Object,Object>)o;
    }
    static Object cloneValue(Object v)throws Exception{
        if(v.getClass().isArray()){int n=Array.getLength(v);Object a=Array.newInstance(v.getClass().componentType(),n);System.arraycopy(v,0,a,0,n);return a;}
        if(v instanceof BitSet b)return b.clone();
        if(v instanceof Map<?,?>){try{return v.getClass().getMethod("clone").invoke(v);}catch(NoSuchMethodException e){if(v instanceof HashMap<?,?> m)return m.clone();throw e;}}
        throw new IllegalStateException("unsupported registry snapshot type "+v.getClass().getName());
    }
}
