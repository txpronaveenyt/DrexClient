package space.drexclient.menu;

import org.objectweb.asm.*;

public final class MenuAgent implements Opcodes {
    private static final String UI = "space/drexclient/menu/GameMenu";

    private static final String LOGO = "space/drexclient/menu/LoadingLogo";

    public static byte[] transformLogo(String name, byte[] bytes) {
        int nested = name.indexOf('$');
        String overlay = nested < 0 ? name : name.substring(0, nested);
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        Handle fill = nested < 0 ? findLoadingFill(reader) : null;
        boolean[] changed = {false};
        reader.accept(new ClassVisitor(ASM9, writer) {
            @Override public MethodVisitor visitMethod(int flags, String method, String desc, String sig, String[] ex) {
                MethodVisitor target = super.visitMethod(flags, method, desc, sig, ex);
                if (nested < 0 && (flags & ACC_STATIC) == 0) {
                    if (desc.startsWith("(L") && desc.endsWith(";IIF)V"))
                        return loadingFrame(target, changed, fill, Type.getArgumentTypes(desc)[0].getInternalName());
                    if (desc.startsWith("(L") && desc.endsWith(";IIIIF)V"))
                        return loadingBar(target, changed);
                }
                if (nested < 0) return target;
                return new MethodVisitor(ASM9, target) {
                    String textureField, fieldType;

                    @Override public void visitFieldInsn(int op, String owner, String field, String type) {
                        if (op == GETSTATIC && overlay.equals(owner) && type.startsWith("L")) {
                            textureField = field;
                            fieldType = type;
                        }
                        super.visitFieldInsn(op, owner, field, type);
                    }

                    @Override public void visitMethodInsn(int op, String owner, String method, String type, boolean itf) {
                        if (op == INVOKESTATIC && textureField != null && type.startsWith("(Ljava/io/InputStream;)L")) {
                            super.visitFieldInsn(GETSTATIC, overlay, textureField, fieldType);
                            super.visitMethodInsn(INVOKESTATIC, LOGO, "select",
                                    "(Ljava/io/InputStream;Ljava/lang/Object;)Ljava/io/InputStream;", false);
                            changed[0] = true;
                        }
                        super.visitMethodInsn(op, owner, method, type, itf);
                    }
                };
            }
        }, ClassReader.EXPAND_FRAMES);
        return changed[0] ? writer.toByteArray() : null;
    }

    private static Handle findLoadingFill(ClassReader reader) {
        Handle[] fill = {null};
        reader.accept(new ClassVisitor(ASM9) {
            @Override public MethodVisitor visitMethod(int flags, String method, String desc, String sig, String[] ex) {
                if (!desc.startsWith("(L") || !desc.endsWith(";IIIIF)V")) return null;
                String context = Type.getArgumentTypes(desc)[0].getDescriptor();
                return new MethodVisitor(ASM9) {
                    @Override public void visitMethodInsn(int op, String owner, String name, String type, boolean itf) {
                        if (op == INVOKEVIRTUAL && type.equals("(IIIII)V"))
                            fill[0] = new Handle(H_INVOKEVIRTUAL, owner, name, type, itf);
                        if (op == INVOKESTATIC && type.equals("(" + context + "IIIII)V"))
                            fill[0] = new Handle(H_INVOKESTATIC, owner, name, type, itf);
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return fill[0];
    }

    private static MethodVisitor loadingFrame(MethodVisitor target, boolean[] changed, Handle fill, String graphicsType) {
        return new MethodVisitor(ASM9, target) {
            int centerFactors;
            int opacity = -1;
            String widthGetter, heightGetter;

            boolean haveOpacity, haveGraphics = true;

            // Expanded frames omit the second slot of long and double locals.
            private Object localAt(Object[] locals, int count, int slot) {
                for (int i = 0, at = 0; i < count; i++) {
                    if (at == slot) return locals[i];
                    at += LONG.equals(locals[i]) || DOUBLE.equals(locals[i]) ? 2 : 1;
                }
                return TOP;
            }

            @Override public void visitFrame(int type, int count, Object[] locals, int stackCount, Object[] stack) {
                haveOpacity = FLOAT.equals(localAt(locals, count, opacity));
                haveGraphics = graphicsType.equals(localAt(locals, count, 1));
                super.visitFrame(type, count, locals, stackCount, stack);
            }

            @Override public void visitInsn(int op) {
                if (op == RETURN)
                    super.visitMethodInsn(INVOKESTATIC, LOGO, "finishFrame", "()V", false);
                super.visitInsn(op);
            }

            @Override public void visitVarInsn(int op, int index) {
                if (op == FSTORE) opacity = index;
                if (op >= ISTORE && op <= ASTORE) {
                    int end = index + ((op == LSTORE || op == DSTORE) ? 2 : 1);
                    if (opacity >= index && opacity < end) haveOpacity = op == FSTORE;
                    if (index <= 1 && 1 < end) haveGraphics = false;
                }
                super.visitVarInsn(op, index);
            }

            @Override public void visitLdcInsn(Object value) {
                if (Double.valueOf(0.5).equals(value) && centerFactors == 0 &&
                        fill != null && haveGraphics && heightGetter != null && haveOpacity) {
                    super.visitLdcInsn(fill);
                    super.visitVarInsn(ALOAD, 1);
                    super.visitVarInsn(ALOAD, 1);
                    super.visitMethodInsn(INVOKEVIRTUAL, graphicsType, widthGetter, "()I", false);
                    super.visitVarInsn(ALOAD, 1);
                    super.visitMethodInsn(INVOKEVIRTUAL, graphicsType, heightGetter, "()I", false);
                    super.visitVarInsn(FLOAD, opacity);
                    super.visitMethodInsn(INVOKESTATIC, "space/drexclient/menu/LoadingScenery", "draw",
                            "(Ljava/lang/invoke/MethodHandle;Ljava/lang/Object;IIF)V", false);
                }
                // The first two half-size factors center the logo on X and Y.
                if (Double.valueOf(0.5).equals(value) && ++centerFactors == 2) {
                    super.visitMethodInsn(INVOKESTATIC, LOGO, "verticalCenter", "()D", false);
                    changed[0] = true;
                } else if (Double.valueOf(0.8325).equals(value)) {
                    super.visitLdcInsn(0.72);
                    changed[0] = true;
                } else {
                    super.visitLdcInsn(value);
                }
            }

            @Override public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
                if (centerFactors == 0 && op == INVOKEVIRTUAL && graphicsType.equals(owner) && "()I".equals(desc)) {
                    if (widthGetter == null) widthGetter = name;
                    else if (heightGetter == null && !widthGetter.equals(name)) heightGetter = name;
                }
                super.visitMethodInsn(op, owner, name, desc, itf);
                if (owner.equals("java/util/function/IntSupplier") && name.equals("getAsInt") && desc.equals("()I")) {
                    super.visitMethodInsn(INVOKESTATIC, LOGO, "background", "(I)I", false);
                    changed[0] = true;
                }
            }
        };
    }

    private static MethodVisitor loadingBar(MethodVisitor target, boolean[] changed) {
        return new MethodVisitor(ASM9, target) {
            @Override public void visitFieldInsn(int op, String owner, String field, String type) {
                super.visitFieldInsn(op, owner, field, type);
                if (op == GETFIELD && type.equals("F")) {
                    super.visitInsn(DUP);
                    super.visitVarInsn(FLOAD, 6);
                    super.visitMethodInsn(INVOKESTATIC, LOGO, "barSample", "(FF)V", false);
                }
            }

            @Override public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) {
                super.visitMethodInsn(op, owner, name, desc, itf);
                if (op == INVOKESTATIC && desc.equals("(IIII)I")) {
                    super.visitMethodInsn(INVOKESTATIC, LOGO, "barColor", "(I)I", false);
                    changed[0] = true;
                }
            }
        };
    }

    public static byte[] transformMenu(String name, byte[] bytes) {
        if (name == null) return null;
        String n = name.substring(name.lastIndexOf('/')+1);
        boolean light = n.matches("class_765|fjw|gey");
        boolean keyboard = n.matches("gfi|class_309|enm|fgn");
        boolean mouse = n.matches("gfk|class_312|eno|fgp");
        boolean hud = n.matches("giq|class_329|eow|fhy");
        boolean tab = n.matches("eqg|fjn|gkg|class_355");
        boolean title = n.matches("gsd|class_442|euw|fof");
        boolean pause = n.matches("grx|class_433|eul|fny");
        if (!(light || keyboard || mouse || hud || title || pause || tab)) return null;
        ClassReader reader = new ClassReader(bytes);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(ASM9,writer) {
            public MethodVisitor visitMethod(int flags,String m,String d,String sig,String[] ex) {
                MethodVisitor target = super.visitMethod(flags,m,d,sig,ex);
                if(light && (flags & ACC_STATIC)!=0 && m.matches("a|method_23284") &&
                        (d.equals("(Ldfk;I)F") || d.equals("(Ldwy;I)F") || d.equals("(Lnet/minecraft/class_2874;I)F"))){
                    return new MethodVisitor(ASM9,target){
                        public void visitInsn(int op){
                            if(op==FRETURN)super.visitMethodInsn(INVOKESTATIC,UI,"brightness","(F)F",false);
                            super.visitInsn(op);
                        }
                    };
                }
                if ((flags & ACC_STATIC)!=0) return target;
                if(tab && n.equals("class_355") && d.startsWith("(Lnet/minecraft/class_332;I")){
                    return new MethodVisitor(ASM9,target){
                        public void visitMethodInsn(int op,String owner,String name,String desc,boolean itf){
                            if(name.equals("method_27535") && owner.equals("net/minecraft/class_332")){
                                // Retain the original text draw operands while painting the reserved prefix.
                                for(int slot=5;slot>=0;slot--)super.visitVarInsn(slot>=3?ISTORE:ASTORE,64+slot);
                                super.visitVarInsn(ALOAD,64);super.visitVarInsn(ALOAD,66);
                                super.visitVarInsn(ILOAD,67);super.visitVarInsn(ILOAD,68);
                                super.visitMethodInsn(INVOKESTATIC,UI,"tabIcon","(Ljava/lang/Object;Ljava/lang/Object;II)V",false);
                                for(int slot=0;slot<6;slot++)super.visitVarInsn(slot>=3?ILOAD:ALOAD,64+slot);
                            }
                            super.visitMethodInsn(op,owner,name,desc,itf);
                        }
                    };
                }
                if(tab && m.matches("a|method_1918") && (d.equals("(Lffb;)Lsw;") ||
                        d.equals("(Lfzq;)Lwz;") || d.equals("(Lhiq;)Lyh;") ||
                        d.equals("(Lnet/minecraft/class_640;)Lnet/minecraft/class_2561;"))) {
                    return new MethodVisitor(ASM9,target) {
                        public void visitInsn(int opcode) {
                            if(opcode==ARETURN) {
                                super.visitVarInsn(ALOAD,1);
                                super.visitMethodInsn(INVOKESTATIC,UI,"badgeName","(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",false);
                                super.visitTypeInsn(CHECKCAST,Type.getReturnType(d).getInternalName());
                            }
                            super.visitInsn(opcode);
                        }
                    };
                }
                boolean character=keyboard && d.equals("(JII)V") && m.matches("a|method_1457");
                boolean key=keyboard && d.equals("(JIIII)V") && m.matches("a|method_1466");
                boolean click=mouse && d.equals("(JIII)V") && m.matches("a|method_1601");
                boolean keyRecord=keyboard && m.matches("a|method_1466") && (d.equals("(JILnet/minecraft/class_11908;)V")||d.equals("(JILgzb;)V"));
                boolean clickRecord=mouse && m.matches("a|method_1601") && (d.equals("(JLnet/minecraft/class_11910;I)V")||d.equals("(JLgzd;I)V"));
                boolean charRecord=keyboard && m.matches("a|method_1457") && (d.equals("(JLnet/minecraft/class_11905;)V")||d.equals("(JLgyy;)V"));
                boolean screen=(title||pause) && d.startsWith("(L") && d.endsWith(";IIF)V") && m.matches("a|method_25394");
                boolean drawHud=hud && m.matches("a|method_1753") && (d.equals("(Leox;F)V")
                        || d.equals("(Lfhz;Lfgf;)V") || d.equals("(Lgir;Lgez;)V") || d.equals("(Lnet/minecraft/class_332;F)V")
                        || d.equals("(Lnet/minecraft/class_332;Lnet/minecraft/class_9779;)V"));
                if (!(keyRecord||clickRecord||charRecord||character||key||click||screen||drawHud)) return target;
                return new MethodVisitor(ASM9,target) {
                    public void visitCode() {
                        super.visitCode();
                        if(drawHud){
                            super.visitVarInsn(ALOAD,1);
                            super.visitMethodInsn(INVOKESTATIC,UI,"beginHud","(Ljava/lang/Object;)V",false);
                            return;
                        }
                        if(screen) {
                            visitVarInsn(ALOAD,0);visitVarInsn(ALOAD,1);visitVarInsn(ILOAD,2);
                            visitVarInsn(ILOAD,3);visitVarInsn(FLOAD,4);visitInsn(title?ICONST_1:ICONST_0);
                            visitMethodInsn(INVOKESTATIC,UI,"render","(Ljava/lang/Object;Ljava/lang/Object;IIFZ)Z",false);
                        } else if(keyRecord||charRecord||clickRecord){
                            String record=Type.getArgumentTypes(d)[keyRecord?2:1].getInternalName();
                            String accessor=keyRecord?"comp_4795":charRecord?"comp_4793":"comp_4801";
                            if(!record.contains("/"))accessor=keyRecord?"t":charRecord?"c":"t";
                            if(clickRecord||keyRecord)visitVarInsn(ALOAD,0);
                            visitVarInsn(ALOAD,keyRecord?4:3);
                            visitMethodInsn(INVOKEVIRTUAL,record,accessor,"()I",false);
                            if(!charRecord)visitVarInsn(ILOAD,keyRecord?3:4);
                            visitMethodInsn(INVOKESTATIC,UI,keyRecord?"key":charRecord?"character":"click",
                                keyRecord?"(Ljava/lang/Object;II)Z":charRecord?"(I)Z":"(Ljava/lang/Object;II)Z",false);
                        } else if(character){
                            visitVarInsn(ILOAD,3);visitMethodInsn(INVOKESTATIC,UI,"character","(I)Z",false);
                        } else if(key) {
                            visitVarInsn(ALOAD,0);visitVarInsn(ILOAD,3);visitVarInsn(ILOAD,5);
                            visitMethodInsn(INVOKESTATIC,UI,"key","(Ljava/lang/Object;II)Z",false);
                        } else {
                            visitVarInsn(ALOAD,0);visitVarInsn(ILOAD,3);visitVarInsn(ILOAD,4);
                            visitMethodInsn(INVOKESTATIC,UI,"click","(Ljava/lang/Object;II)Z",false);
                        }
                        Label original=new Label();visitJumpInsn(IFEQ,original);visitInsn(RETURN);
                        visitLabel(original);visitFrame(F_SAME,0,null,0,null);
                    }
                    public void visitInsn(int opcode) {
                        if(drawHud && opcode==RETURN) {
                            super.visitMethodInsn(INVOKESTATIC,UI,"endHud","()V",false);
                        }
                        super.visitInsn(opcode);
                    }
                };
            }
        },0);
        return writer.toByteArray();
    }
}
